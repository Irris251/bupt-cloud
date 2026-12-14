package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.network.ElectricityClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElectricityParserTest {

    @Test
    fun mapsShaheBuildingIdsAndLegacyAliases() {
        // 雁北园 1-6号楼 -> 001000001001001..006
        val d2FromLegacy = ElectricityClient.findBuilding("沙河校区雁北园D2楼", 2)
        assertEquals("001000001001005", d2FromLegacy.id)
        assertEquals("雁北5号楼(原D2)", d2FromLegacy.shortLabel)

        val d2FromNewName = ElectricityClient.findBuilding("沙河校区雁北园5号楼", 2)
        assertEquals("001000001001005", d2FromNewName.id)

        val d1 = ElectricityClient.findBuilding("雁北D1", 2)
        assertEquals("001000001001004", d1.id)

        val s2 = ElectricityClient.findBuilding("沙河校区雁南园S2楼", 2)
        assertEquals("001000001002001", s2.id)
        assertEquals("雁南1号楼(原S2)", s2.shortLabel)

        // 雁西园服务端非顺序 buildingID 映射校验
        val yx1 = ElectricityClient.findBuilding("沙河校区雁西园1号楼", 2)
        assertEquals("001000001003003", yx1.id)
        assertEquals(9, yx1.defaultFloors.size)

        val yx5 = ElectricityClient.findBuilding("沙河校区雁西园5号楼", 2)
        assertEquals("001000001003001", yx5.id)
        assertEquals(10, yx5.defaultFloors.size)

        // 充值入口按校区分流
        assertEquals("https://shgyfk.bupt.edu.cn/h5/bindroom", ElectricityClient.rechargeUrlForArea(2))
        assertEquals("https://app.bupt.edu.cn/buptdf/wap/default/chong", ElectricityClient.rechargeUrlForArea(1))
    }

    @Test
    fun computesShaheSha256LoginSign() {
        val sign = ElectricityClient.computeShaheLoginSign(1700000000L, "1234")
        assertEquals(64, sign.length)
        assertTrue(sign.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun parsesShaheMeterStatusPickingElectricMeter() {
        val raw = JSONObject(
            """
            {
              "msg": "success",
              "code": 0,
              "data": [
                {
                  "meterID": 999,
                  "comAddress": "W001",
                  "type": "水表",
                  "leftMoney": "12.00"
                },
                {
                  "meterID": 1560,
                  "comAddress": "190815001331",
                  "piplineName": "雁北园5号楼203",
                  "type": "电表",
                  "meterData": "7157.1000",
                  "leftMoney": "46.38",
                  "preUseDay": "17.7",
                  "meterStatus": "合闸-",
                  "updateDateTime": "2026-12-09 13:36:06",
                  "price": "0.4800",
                  "buildingName": "203"
                }
              ]
            }
            """.trimIndent()
        )
        val info = ElectricityClient.parseShaheMeterInfo(raw, "雁北5号楼(原D2)", "2层", "203")
        assertEquals(46.38, info.surplus, 1e-4)
        assertEquals(0.48, info.price, 1e-4)
        assertEquals(96.625, info.remainingKwh, 1e-2)
        assertEquals(7157.1, info.totalConsumedKwh!!, 1e-4)
        assertEquals("190815001331", info.meterNumber)
        assertEquals("合闸", info.meterStatus)
        assertEquals("17.7", info.preUseDay)
        assertFalse(info.isLowBalance)

        // 欠费/负余额场景
        val negRaw = JSONObject(
            """
            {
              "code": 0,
              "data": [
                {
                  "type": "电表",
                  "leftMoney": "-1.93",
                  "price": "0.4800",
                  "meterStatus": "保电-余额低于阀值(报警)",
                  "buildingName": "1001"
                }
              ]
            }
            """.trimIndent()
        )
        val negInfo = ElectricityClient.parseShaheMeterInfo(negRaw, "雁西5号楼", "十层", "1001")
        assertEquals(-1.93, negInfo.surplus, 1e-4)
        assertTrue(negInfo.isLowBalance)
    }

    @Test
    fun infersAndNormalizesFloorNamesForShaheAndXitucheng() {
        val yb5 = ElectricityClient.findBuilding("001000001001005", 2)
        assertEquals("2层", ElectricityClient.inferFloorName("203", yb5.defaultFloors, 2))
        assertEquals("5层", ElectricityClient.inferFloorName("512", yb5.defaultFloors, 2))

        val yx5 = ElectricityClient.findBuilding("001000001003001", 2)
        assertEquals("10层", ElectricityClient.inferFloorName("1001", yx5.defaultFloors, 2))
        assertEquals("7层", ElectricityClient.inferFloorName("708-1", yx5.defaultFloors, 2))
        assertEquals("10层", ElectricityClient.inferFloorName("1001-2", yx5.defaultFloors, 2))
        assertEquals("2层", ElectricityClient.inferFloorName("D2-203", yb5.defaultFloors, 2))

        assertEquals("2", ElectricityClient.normalizeFloorKey("2层"))
        assertEquals("2", ElectricityClient.normalizeFloorKey("二层"))
        assertEquals("10", ElectricityClient.normalizeFloorKey("十层"))
        assertEquals("-1", ElectricityClient.normalizeFloorKey("负一层"))

        val xue1 = ElectricityClient.findBuilding("学一楼", 1)
        assertEquals("3", ElectricityClient.inferFloorName("308", xue1.defaultFloors, 1))
    }

    @Test
    fun dormZoneGroupsCoverAllBuildingsWithoutLossOrDuplication() {
        for (areaId in listOf(1, 2)) {
            val allBuildings = ElectricityClient.buildingsForArea(areaId)
            val groups = cn.edu.bupt.cloud.ui.screens.dormZoneGroupsForArea(areaId)
            val groupedIds = groups.flatMap { it.buildings }.map { it.id }
            assertEquals(allBuildings.size, groupedIds.size)
            assertEquals(allBuildings.map { it.id }.toSet(), groupedIds.toSet())
        }
    }

    @Test
    fun scoresRoomMatchesAvoidingFalseDigitSuffixMatches() {
        assertEquals(4, ElectricityClient.roomMatchScore("203", "001000001001005000002003", "203"))
        assertEquals(4, ElectricityClient.roomMatchScore("203室", "100203", "203"))
        assertEquals(3, ElectricityClient.roomMatchScore("D2-203", "100203", "203"))
        assertEquals(2, ElectricityClient.roomMatchScore("1203", "101203", "203"))
        assertEquals(0, ElectricityClient.roomMatchScore("408", "100408", "203"))
    }

    @Test
    fun parsesXituchengEnvelopeAndBalance() {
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
                  "parName": "学一楼",
                  "floorName": "3"
                }
              }
            }
        """.trimIndent()
        val data = ElectricityClient.extractXituchengEnvelopeData(raw, "/search") as JSONObject
        val info = ElectricityClient.parseXituchengElectricityInfo(data, "学一楼", "3", "308", "M308")
        assertEquals(24.0, info.surplus, 1e-4)
        assertEquals(0.48, info.price, 1e-4)
        assertEquals(50.0, info.remainingKwh, 1e-2)
        assertEquals(312.5, info.totalConsumedKwh!!, 1e-4)
        assertFalse(info.isLowBalance)
    }

    @Test(expected = ElectricityClient.AuthExpiredException::class)
    fun detectsXituchengAuthExpiredEnvelope() {
        ElectricityClient.extractXituchengEnvelopeData("""{"e": 10013, "m": "用户信息已失效,请重新进入页面"}""", "/floor")
    }
}
