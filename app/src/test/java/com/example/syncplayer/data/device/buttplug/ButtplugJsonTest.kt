package com.example.syncplayer.data.device.buttplug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtplugJsonTest {

    @Test
    fun `request server info defaults to protocol v2`() {
        val json = ButtplugJson.serialize(
            RequestServerInfo(id = 1, clientName = "SyncPlayer")
        )

        assertTrue(json.contains("\"MessageVersion\":2"))
    }

    @Test
    fun `scalar command serializes rotate actuator`() {
        val json = ButtplugJson.serialize(
            ScalarCmd(
                id = 7,
                deviceIndex = 2,
                scalars = listOf(
                    Scalar(index = 0, scalar = 0.5, actuatorType = "Rotate")
                )
            )
        )

        assertTrue(json.contains("\"ScalarCmd\""))
        assertTrue(json.contains("\"DeviceIndex\":2"))
        assertTrue(json.contains("\"Scalar\":0.5"))
        assertTrue(json.contains("\"ActuatorType\":\"Rotate\""))
    }

    @Test
    fun `device list parses scalar command feature count`() {
        val json = """
            [
              {
                "DeviceList": {
                  "Id": 2,
                  "Devices": [
                    {
                      "DeviceIndex": 0,
                      "DeviceName": "U.F.O TW",
                      "DeviceMessages": {
                        "ScalarCmd": {
                          "FeatureCount": 2,
                          "StepCount": [20, 20]
                        }
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val msg = ButtplugJson.deserializeBatch(json).single() as DeviceList

        assertEquals(2, msg.devices.single().deviceMessages.scalarCmd?.featureCount)
        assertEquals(null, msg.devices.single().deviceMessages.rotateCmd)
    }
}
