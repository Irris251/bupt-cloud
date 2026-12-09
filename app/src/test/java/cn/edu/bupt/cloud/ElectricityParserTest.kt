package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.network.ElectricityClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElectricityParserTest {

    @Test
    fun infersFloorForShaheAndXitucheng() {
        val shaheA = ElectricityClient.findBuilding("沙河校区雁北园A楼", 2)
        assertEquals("5层", ElectricityClient.inferFloorName("512", shaheA.defaultFloors, 2))
        assertEquals("1层", ElectricityClient.inferFloorName("A楼101", shaheA.defaultFloors, 2))

        val xue1 = ElectricityClient.findBuilding("学一楼", 1)
        assertEquals("3", ElectricityClient.inferFloorName("308", xue1.defaultFloors, 1))
    }

    @Test
    fun scoresRoomMatchesBySpecificity() {
        assertEquals(3, ElectricityClient.roomMatchScore("A-512", "100512", "A512"))
        assertEquals(2, ElectricityClient.roomMatchScore("雁北园A楼512", "100512", "512"))
        assertEquals(1, ElectricityClient.roomMatchScore("512室", "999", "512"))
        assertEquals(0, ElectricityClient.roomMatchScore("408", "100408", "512"))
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
                  "parName": "沙河校区雁北园A楼",
                  "floorName": "5层"
                }
              }
            }
        """.trimIndent()
        val data = ElectricityClient.extractEnvelopeData(raw, "/search") as JSONObject
        val info = ElectricityClient.parseElectricityInfo(
            data = data,
            building = "沙河校区雁北园A楼",
            floor = "5层",
            room = "512",
            meterNumber = "M512"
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
    fun parsesLiveAreaIdsAndMatchesLivePartIds() {
        val html = """
            <select id="area">
              <option value="1">西土城校区</option>
              <option value="2">沙河校区</option>
            </select>
        """.trimIndent()
        val areaMap = ElectricityClient.parseAreaIdsFromHtml(html)
        assertEquals("1", areaMap[1])
        assertEquals("2", areaMap[2])

        val partsJson = """[{"partmentId":"uuid-d2","partmentName":"雁北园D2楼"}]"""
        val parts = ElectricityClient.parsePartItems(org.json.JSONArray(partsJson))
        val d2 = ElectricityClient.findBuilding("沙河校区雁北园D2楼", 2)
        assertEquals("uuid-d2", ElectricityClient.matchLivePartmentId(d2, parts))
    }
}
