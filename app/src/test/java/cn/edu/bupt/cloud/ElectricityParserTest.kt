package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.network.ElectricityClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElectricityParserTest {

    @Test
    fun mapsShaheRenamedBuildingsAndLegacyAliases() {
        // 雁北园 1-6号楼 对应 原 A/B/C/D1/D2/E
        val d2 = ElectricityClient.findBuilding("沙河校区雁北园D2楼", 2)
        assertEquals("沙河校区雁北园5号楼", d2.id)
        assertEquals("雁北5号楼(原D2)", d2.shortLabel)

        val d1 = ElectricityClient.findBuilding("雁北D1", 2)
        assertEquals("沙河校区雁北园4号楼", d1.id)
        assertEquals("雁北4号楼(原D1)", d1.shortLabel)

        val e = ElectricityClient.findBuilding("沙河校区雁北园E楼", 2)
        assertEquals("沙河校区雁北园6号楼", e.id)

        // 雁南园 1-5号楼 对应 原 S2/S3/S4/S5/S6
        val s2 = ElectricityClient.findBuilding("沙河校区雁南园S2楼", 2)
        assertEquals("沙河校区雁南园1号楼", s2.id)
        assertEquals("雁南1号楼(原S2)", s2.shortLabel)

        val s6 = ElectricityClient.findBuilding("雁南S6", 2)
        assertEquals("沙河校区雁南园5号楼", s6.id)

        // 雁西园
        val yx1 = ElectricityClient.findBuilding("沙河校区雁西园1号楼", 2)
        assertEquals("雁西1号楼", yx1.shortLabel)
    }

    @Test
    fun matchesD2Room203AcrossAllLivePartNameVariants() {
        val d2 = ElectricityClient.findBuilding("沙河校区雁北园D2楼", 2)

        val variants = listOf(
            """[{"partmentId":"沙河校区雁北园5号楼","partmentName":"沙河校区雁北园5号楼"}]""" to "沙河校区雁北园5号楼",
            """[{"partmentId":"uuid-yb5","partmentName":"雁北园5号楼"}]""" to "uuid-yb5",
            """[{"partmentId":"uuid-yb5b","partmentName":"沙河雁北5号楼"}]""" to "uuid-yb5b",
            """[{"partmentId":"uuid-d2","partmentName":"沙河校区雁北园D2楼"}]""" to "uuid-d2"
        )
        for ((json, expectedId) in variants) {
            val parts = ElectricityClient.parsePartItems(JSONArray(json))
            assertEquals(expectedId, ElectricityClient.matchLivePartmentId(d2, parts))
        }

        val candidates = ElectricityClient.buildCandidatePartmentIds(d2, emptyList())
        assertTrue(candidates.contains("沙河校区雁北园5号楼"))
        assertTrue(candidates.contains("雁北园5号楼"))
        assertTrue(candidates.contains("沙河校区雁北园D2楼"))
    }

    @Test
    fun infersAndNormalizesFloorNamesForShaheAndXitucheng() {
        val yb5 = ElectricityClient.findBuilding("沙河校区雁北园5号楼", 2)
        assertEquals("2层", ElectricityClient.inferFloorName("203", yb5.defaultFloors, 2))
        assertEquals("5层", ElectricityClient.inferFloorName("512", yb5.defaultFloors, 2))
        assertEquals("1层", ElectricityClient.inferFloorName("D2-101", yb5.defaultFloors, 2))

        assertEquals("2", ElectricityClient.normalizeFloorKey("2层"))
        assertEquals("2", ElectricityClient.normalizeFloorKey("二层"))
        assertEquals("2", ElectricityClient.normalizeFloorKey("2楼"))
        assertEquals("2", ElectricityClient.normalizeFloorKey("F2"))
        assertEquals("-1", ElectricityClient.normalizeFloorKey("负一层"))

        val xue1 = ElectricityClient.findBuilding("学一楼", 1)
        assertEquals("3", ElectricityClient.inferFloorName("308", xue1.defaultFloors, 1))
    }

    @Test
    fun scoresRoomMatchesAvoidingFalseDigitSuffixMatches() {
        assertEquals(4, ElectricityClient.roomMatchScore("203", "100203", "203"))
        assertEquals(4, ElectricityClient.roomMatchScore("203室", "100203", "203"))
        assertEquals(3, ElectricityClient.roomMatchScore("雁北5号楼203", "100203", "203"))
        assertEquals(3, ElectricityClient.roomMatchScore("D2-203", "100203", "203"))
        assertEquals(2, ElectricityClient.roomMatchScore("1203", "101203", "203"))
        assertEquals(0, ElectricityClient.roomMatchScore("408", "100408", "203"))
    }

    @Test
    fun parsesEnvelopeAndElectricityBalance() {
        val raw = """
            {
              "e": 0,
              "m": "操作成功",
              "d": {
                "data": {
                  "surplus": "24.00",
                  "price": "0.48",
                  "vTotal": "312.5",
                  "time": "2026-12-09 18:00:00",
                  "parName": "沙河校区雁北园5号楼",
                  "floorName": "2层"
                }
              }
            }
        """.trimIndent()
        val data = ElectricityClient.extractEnvelopeData(raw, "/search") as JSONObject
        val info = ElectricityClient.parseElectricityInfo(
            data = data,
            building = "沙河校区雁北园5号楼",
            floor = "2层",
            room = "203",
            meterNumber = "M203"
        )
        assertEquals(24.0, info.surplus, 1e-4)
        assertEquals(0.48, info.price, 1e-4)
        assertEquals(50.0, info.remainingKwh, 1e-2)
        assertEquals(312.5, info.totalConsumedKwh!!, 1e-4)
        assertFalse(info.isLowBalance)

        val lowRaw = JSONObject("""{"surplus": "6.5", "price": "0.48"}""")
        val lowInfo = ElectricityClient.parseElectricityInfo(lowRaw, "学一楼", "3", "308", "M308")
        assertTrue(lowInfo.isLowBalance)
    }

    @Test(expected = ElectricityClient.AuthExpiredException::class)
    fun detectsAuthExpiredEnvelope() {
        ElectricityClient.extractEnvelopeData("""{"e": 1, "m": "登录失效，请先登录"}""", "/search")
    }

    @Test(expected = ElectricityClient.AuthExpiredException::class)
    fun detectsEai10013ExpiredEnvelope() {
        ElectricityClient.extractEnvelopeData("""{"e": 10013, "m": "用户信息已失效,请重新进入页面"}""", "/floor")
    }

    @Test(expected = ElectricityClient.UpstreamConnectException::class)
    fun classifiesUpstreamCurl7Error() {
        ElectricityClient.extractEnvelopeData("""{"e": 1, "m": "7："}""", "/floor")
    }

    @Test
    fun parsesLiveAreaIdsAndAnnotatesDisplayLabels() {
        val html = """
            <select id="area">
              <option value="1">西土城校区</option>
              <option value="2">沙河校区</option>
            </select>
        """.trimIndent()
        val areaMap = ElectricityClient.parseAreaIdsFromHtml(html)
        assertEquals("1", areaMap[1])
        assertEquals("2", areaMap[2])

        assertEquals("雁北5号楼(原D2)", ElectricityClient.annotateDisplayLabel("沙河校区雁北园5号楼"))
        assertEquals("雁北5号楼(原D2)", ElectricityClient.annotateDisplayLabel("沙河校区雁北园D2楼"))
        assertEquals("雁南1号楼(原S2)", ElectricityClient.annotateDisplayLabel("沙河校区雁南园1号楼"))
        assertEquals("雁西3号楼", ElectricityClient.annotateDisplayLabel("沙河校区雁西园3号楼"))
    }
}
