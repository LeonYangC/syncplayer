package com.example.syncplayer.data.device.buttplug

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
sealed class ButtplugMessage {
    @SerialName("Id")
    abstract val id: Int
}

@Serializable
@SerialName("RequestServerInfo")
data class RequestServerInfo(
    @SerialName("Id") override val id: Int,
    @SerialName("ClientName") val clientName: String,
    @SerialName("MessageVersion") val messageVersion: Int = 2
) : ButtplugMessage()

@Serializable
@SerialName("ServerInfo")
data class ServerInfo(
    @SerialName("Id") override val id: Int,
    @SerialName("ServerName") val serverName: String,
    @SerialName("MessageVersion") val messageVersion: Int,
    @SerialName("MaxPingTime") val maxPingTime: Int
) : ButtplugMessage()

@Serializable
@SerialName("StartScanning")
data class StartScanning(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
@SerialName("StopScanning")
data class StopScanning(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
@SerialName("ScanningFinished")
data class ScanningFinished(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
@SerialName("RequestDeviceList")
data class RequestDeviceList(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
@SerialName("DeviceList")
data class DeviceList(
    @SerialName("Id") override val id: Int,
    @SerialName("Devices") val devices: List<DeviceInfoMsg>
) : ButtplugMessage()

@Serializable
@SerialName("DeviceAdded")
data class DeviceAdded(
    @SerialName("Id") override val id: Int,
    @SerialName("DeviceIndex") val deviceIndex: Int,
    @SerialName("DeviceName") val deviceName: String,
    @SerialName("DeviceMessages") val deviceMessages: DeviceMessages
) : ButtplugMessage()

@Serializable
@SerialName("DeviceRemoved")
data class DeviceRemoved(
    @SerialName("Id") override val id: Int,
    @SerialName("DeviceIndex") val deviceIndex: Int
) : ButtplugMessage()

@Serializable
@SerialName("RotateCmd")
data class RotateCmd(
    @SerialName("Id") override val id: Int,
    @SerialName("DeviceIndex") val deviceIndex: Int,
    @SerialName("Rotations") val rotations: List<Rotation>
) : ButtplugMessage()

@Serializable
@SerialName("ScalarCmd")
data class ScalarCmd(
    @SerialName("Id") override val id: Int,
    @SerialName("DeviceIndex") val deviceIndex: Int,
    @SerialName("Scalars") val scalars: List<Scalar>
) : ButtplugMessage()

@Serializable
@SerialName("StopDeviceCmd")
data class StopDeviceCmd(
    @SerialName("Id") override val id: Int,
    @SerialName("DeviceIndex") val deviceIndex: Int
) : ButtplugMessage()

@Serializable
@SerialName("Error")
data class ErrorMsg(
    @SerialName("Id") override val id: Int,
    @SerialName("ErrorMessage") val errorMessage: String,
    @SerialName("ErrorCode") val errorCode: Int
) : ButtplugMessage()

@Serializable
@SerialName("Ok")
data class Ok(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
@SerialName("Ping")
data class Ping(@SerialName("Id") override val id: Int) : ButtplugMessage()

@Serializable
data class DeviceInfoMsg(
    @SerialName("DeviceIndex") val deviceIndex: Int,
    @SerialName("DeviceName") val deviceName: String,
    @SerialName("DeviceMessages") val deviceMessages: DeviceMessages
)

@Serializable
data class DeviceMessages(
    @SerialName("ScalarCmd") val scalarCmd: DeviceMessageAttributes? = null,
    @SerialName("RotateCmd") val rotateCmd: DeviceMessageAttributes? = null,
    @SerialName("LinearCmd") val linearCmd: DeviceMessageAttributes? = null,
    @SerialName("VibrateCmd") val vibrateCmd: DeviceMessageAttributes? = null
)

@Serializable
data class DeviceMessageAttributes(
    @SerialName("FeatureCount") val featureCount: Int,
    @SerialName("StepCount") val stepCount: List<Int>? = null
)

@Serializable
data class Rotation(
    @SerialName("Index") val index: Int,
    @SerialName("Speed") val speed: Double,
    @SerialName("Clockwise") val clockwise: Boolean
)

@Serializable
data class Scalar(
    @SerialName("Index") val index: Int,
    @SerialName("Scalar") val scalar: Double,
    @SerialName("ActuatorType") val actuatorType: String
)

object ButtplugJson {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun serialize(msg: ButtplugMessage): String {
        return "[${serializeSingle(msg)}]"
    }

    fun serializeBatch(msgs: List<ButtplugMessage>): String {
        val elements = msgs.map { serializeSingle(it) }
        return "[${elements.joinToString(",")}]"
    }

    fun deserializeBatch(jsonStr: String): List<ButtplugMessage> {
        val jsonArray = json.parseToJsonElement(jsonStr)
        if (jsonArray !is kotlinx.serialization.json.JsonArray) {
            throw IllegalStateException("Expected JSON array, got ${jsonArray::class.simpleName}")
        }
        return jsonArray.map { element ->
            deserializeSingle(element.jsonObject)
        }
    }

    private fun serializeSingle(msg: ButtplugMessage): String {
        val (typeName, bodyJson) = when (msg) {
            is RequestServerInfo -> "RequestServerInfo" to json.encodeToJsonElement(RequestServerInfo.serializer(), msg)
            is ServerInfo -> "ServerInfo" to json.encodeToJsonElement(ServerInfo.serializer(), msg)
            is StartScanning -> "StartScanning" to json.encodeToJsonElement(StartScanning.serializer(), msg)
            is StopScanning -> "StopScanning" to json.encodeToJsonElement(StopScanning.serializer(), msg)
            is ScanningFinished -> "ScanningFinished" to json.encodeToJsonElement(ScanningFinished.serializer(), msg)
            is RequestDeviceList -> "RequestDeviceList" to json.encodeToJsonElement(RequestDeviceList.serializer(), msg)
            is DeviceList -> "DeviceList" to json.encodeToJsonElement(DeviceList.serializer(), msg)
            is DeviceAdded -> "DeviceAdded" to json.encodeToJsonElement(DeviceAdded.serializer(), msg)
            is DeviceRemoved -> "DeviceRemoved" to json.encodeToJsonElement(DeviceRemoved.serializer(), msg)
            is RotateCmd -> "RotateCmd" to json.encodeToJsonElement(RotateCmd.serializer(), msg)
            is ScalarCmd -> "ScalarCmd" to json.encodeToJsonElement(ScalarCmd.serializer(), msg)
            is StopDeviceCmd -> "StopDeviceCmd" to json.encodeToJsonElement(StopDeviceCmd.serializer(), msg)
            is ErrorMsg -> "Error" to json.encodeToJsonElement(ErrorMsg.serializer(), msg)
            is Ok -> "Ok" to json.encodeToJsonElement(Ok.serializer(), msg)
            is Ping -> "Ping" to json.encodeToJsonElement(Ping.serializer(), msg)
        }
        val wrapped = buildJsonObject {
            put(typeName, bodyJson)
        }
        return json.encodeToString(JsonObject.serializer(), wrapped)
    }

    private fun deserializeSingle(jsonObject: JsonObject): ButtplugMessage {
        if (jsonObject.size != 1) {
            throw IllegalStateException("Expected exactly one key in Buttplug message object, got ${jsonObject.keys}")
        }
        val typeName = jsonObject.keys.first()
        val bodyJson = jsonObject[typeName] ?: throw IllegalStateException("Missing body for type $typeName")

        return when (typeName) {
            "RequestServerInfo" -> json.decodeFromJsonElement(RequestServerInfo.serializer(), bodyJson)
            "ServerInfo" -> json.decodeFromJsonElement(ServerInfo.serializer(), bodyJson)
            "StartScanning" -> json.decodeFromJsonElement(StartScanning.serializer(), bodyJson)
            "StopScanning" -> json.decodeFromJsonElement(StopScanning.serializer(), bodyJson)
            "ScanningFinished" -> json.decodeFromJsonElement(ScanningFinished.serializer(), bodyJson)
            "RequestDeviceList" -> json.decodeFromJsonElement(RequestDeviceList.serializer(), bodyJson)
            "DeviceList" -> json.decodeFromJsonElement(DeviceList.serializer(), bodyJson)
            "DeviceAdded" -> json.decodeFromJsonElement(DeviceAdded.serializer(), bodyJson)
            "DeviceRemoved" -> json.decodeFromJsonElement(DeviceRemoved.serializer(), bodyJson)
            "RotateCmd" -> json.decodeFromJsonElement(RotateCmd.serializer(), bodyJson)
            "ScalarCmd" -> json.decodeFromJsonElement(ScalarCmd.serializer(), bodyJson)
            "StopDeviceCmd" -> json.decodeFromJsonElement(StopDeviceCmd.serializer(), bodyJson)
            "Error" -> json.decodeFromJsonElement(ErrorMsg.serializer(), bodyJson)
            "Ok" -> json.decodeFromJsonElement(Ok.serializer(), bodyJson)
            "Ping" -> json.decodeFromJsonElement(Ping.serializer(), bodyJson)
            else -> throw IllegalStateException("Unknown Buttplug message type: $typeName")
        }
    }
}
