package com.plainprint.core.ipp

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

/**
 * Minimal, dependency-free RFC 8010 / 8011 IPP binary protocol codec.
 */
object IppTag {
    // Delimiter tags
    const val OPERATION_ATTRIBUTES: Byte = 0x01
    const val JOB_ATTRIBUTES: Byte = 0x02
    const val END_OF_ATTRIBUTES: Byte = 0x03
    const val PRINTER_ATTRIBUTES: Byte = 0x04
    const val UNSUPPORTED_ATTRIBUTES: Byte = 0x05

    // Out-of-band value tags
    const val UNSUPPORTED: Byte = 0x10
    const val UNKNOWN: Byte = 0x12
    const val NO_VALUE: Byte = 0x13

    // Integer & enum tags
    const val INTEGER: Byte = 0x21
    const val BOOLEAN: Byte = 0x22
    const val ENUM: Byte = 0x23

    // Octet-string / binary tags
    const val OCTET_STRING: Byte = 0x30
    const val DATE_TIME: Byte = 0x31
    const val RESOLUTION: Byte = 0x32
    const val RANGE_OF_INTEGER: Byte = 0x33
    const val BEG_COLLECTION: Byte = 0x34
    const val TEXT_WITH_LANGUAGE: Byte = 0x35
    const val NAME_WITH_LANGUAGE: Byte = 0x36
    const val END_COLLECTION: Byte = 0x37

    // Character-string tags
    const val TEXT_WITHOUT_LANGUAGE: Byte = 0x41
    const val NAME_WITHOUT_LANGUAGE: Byte = 0x42
    const val KEYWORD: Byte = 0x44
    const val URI: Byte = 0x45
    const val URI_SCHEME: Byte = 0x46
    const val CHARSET: Byte = 0x47
    const val NATURAL_LANGUAGE: Byte = 0x48
    const val MIME_MEDIA_TYPE: Byte = 0x49
    const val MEMBER_ATTR_NAME: Byte = 0x4A
}

object IppOperation {
    const val PRINT_JOB: Short = 0x0002
    const val VALIDATE_JOB: Short = 0x0004
    const val CANCEL_JOB: Short = 0x0008
    const val GET_JOB_ATTRIBUTES: Short = 0x0009
    const val GET_PRINTER_ATTRIBUTES: Short = 0x000B
}

sealed class IppValue {
    data class IntVal(val value: Int) : IppValue()
    data class EnumVal(val value: Int) : IppValue()
    data class BoolVal(val value: Boolean) : IppValue()
    data class StringVal(val tag: Byte, val value: String) : IppValue()
    data class RangeVal(val lower: Int, val upper: Int) : IppValue()
    data class ResolutionVal(val crossFeed: Int, val feed: Int, val units: Byte) : IppValue()
    data class RawVal(val tag: Byte, val bytes: ByteArray) : IppValue() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RawVal) return false
            return tag == other.tag && bytes.contentEquals(other.bytes)
        }
        override fun hashCode(): Int = 31 * tag + bytes.contentHashCode()
    }

    fun asStringOrNull(): String? = when (this) {
        is StringVal -> value
        is IntVal -> value.toString()
        is EnumVal -> value.toString()
        is BoolVal -> value.toString()
        else -> null
    }

    fun asIntOrNull(): Int? = when (this) {
        is IntVal -> value
        is EnumVal -> value
        else -> null
    }
}

data class IppAttribute(
    val name: String,
    val values: MutableList<IppValue> = mutableListOf()
) {
    val firstString: String? get() = values.firstOrNull()?.asStringOrNull()
    val firstInt: Int? get() = values.firstOrNull()?.asIntOrNull()
    val allStrings: List<String> get() = values.mapNotNull { it.asStringOrNull() }
    val allInts: List<Int> get() = values.mapNotNull { it.asIntOrNull() }
}

data class IppMessage(
    val versionMajor: Byte = 2,
    val versionMinor: Byte = 0,
    val operationOrStatus: Short,
    val requestId: Int = 1,
    val operationAttributes: MutableMap<String, IppAttribute> = linkedMapOf(),
    val jobAttributes: MutableMap<String, IppAttribute> = linkedMapOf(),
    val printerAttributes: MutableMap<String, IppAttribute> = linkedMapOf(),
    val documentData: ByteArray? = null
) {
    val statusCode: Int get() = operationOrStatus.toInt() and 0xFFFF
    val isSuccess: Boolean get() = statusCode in 0x0000..0x00FF

    fun attr(name: String): IppAttribute? =
        printerAttributes[name] ?: jobAttributes[name] ?: operationAttributes[name]
}

object IppCodec {

    fun encode(message: IppMessage): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        out.writeByte(message.versionMajor.toInt())
        out.writeByte(message.versionMinor.toInt())
        out.writeShort(message.operationOrStatus.toInt())
        out.writeInt(message.requestId)

        if (message.operationAttributes.isNotEmpty()) {
            out.writeByte(IppTag.OPERATION_ATTRIBUTES.toInt())
            writeAttributes(out, message.operationAttributes)
        }
        if (message.jobAttributes.isNotEmpty()) {
            out.writeByte(IppTag.JOB_ATTRIBUTES.toInt())
            writeAttributes(out, message.jobAttributes)
        }
        if (message.printerAttributes.isNotEmpty()) {
            out.writeByte(IppTag.PRINTER_ATTRIBUTES.toInt())
            writeAttributes(out, message.printerAttributes)
        }

        out.writeByte(IppTag.END_OF_ATTRIBUTES.toInt())
        message.documentData?.let { out.write(it) }
        out.flush()
        return baos.toByteArray()
    }

    private fun writeAttributes(out: DataOutputStream, map: Map<String, IppAttribute>) {
        for ((name, attr) in map) {
            val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
            attr.values.forEachIndexed { index, value ->
                val tag = tagFor(value)
                out.writeByte(tag.toInt())
                if (index == 0) {
                    out.writeShort(nameBytes.size)
                    out.write(nameBytes)
                } else {
                    // Additional values in a 1setOf have a 0-length attribute name
                    out.writeShort(0)
                }
                writeValue(out, value)
            }
        }
    }

    private fun tagFor(value: IppValue): Byte = when (value) {
        is IppValue.IntVal -> IppTag.INTEGER
        is IppValue.EnumVal -> IppTag.ENUM
        is IppValue.BoolVal -> IppTag.BOOLEAN
        is IppValue.StringVal -> value.tag
        is IppValue.RangeVal -> IppTag.RANGE_OF_INTEGER
        is IppValue.ResolutionVal -> IppTag.RESOLUTION
        is IppValue.RawVal -> value.tag
    }

    private fun writeValue(out: DataOutputStream, value: IppValue) {
        when (value) {
            is IppValue.IntVal -> {
                out.writeShort(4)
                out.writeInt(value.value)
            }
            is IppValue.EnumVal -> {
                out.writeShort(4)
                out.writeInt(value.value)
            }
            is IppValue.BoolVal -> {
                out.writeShort(1)
                out.writeByte(if (value.value) 1 else 0)
            }
            is IppValue.StringVal -> {
                val bytes = value.value.toByteArray(StandardCharsets.UTF_8)
                out.writeShort(bytes.size)
                out.write(bytes)
            }
            is IppValue.RangeVal -> {
                out.writeShort(8)
                out.writeInt(value.lower)
                out.writeInt(value.upper)
            }
            is IppValue.ResolutionVal -> {
                out.writeShort(9)
                out.writeInt(value.crossFeed)
                out.writeInt(value.feed)
                out.writeByte(value.units.toInt())
            }
            is IppValue.RawVal -> {
                out.writeShort(value.bytes.size)
                out.write(value.bytes)
            }
        }
    }

    fun decode(bytes: ByteArray): IppMessage {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val versionMajor = input.readByte()
        val versionMinor = input.readByte()
        val statusCode = input.readShort()
        val requestId = input.readInt()

        val message = IppMessage(
            versionMajor = versionMajor,
            versionMinor = versionMinor,
            operationOrStatus = statusCode,
            requestId = requestId
        )

        var currentGroup: MutableMap<String, IppAttribute>? = null
        var currentAttrName: String? = null
        var collectionDepth = 0

        while (input.available() > 0) {
            val tag = input.readByte()
            val unsignedTag = tag.toInt() and 0xFF

            if (tag == IppTag.END_OF_ATTRIBUTES) {
                break
            }

            // Delimiter tags (0x00..0x0F) switch the active attribute group
            if (unsignedTag <= 0x0F) {
                collectionDepth = 0
                currentAttrName = null
                currentGroup = when (tag) {
                    IppTag.OPERATION_ATTRIBUTES -> message.operationAttributes
                    IppTag.JOB_ATTRIBUTES -> message.jobAttributes
                    IppTag.PRINTER_ATTRIBUTES -> message.printerAttributes
                    else -> null // Ignore unsupported / unknown groups safely
                }
                continue
            }

            val nameLen = input.readUnsignedShort()
            val nameBytes = ByteArray(nameLen)
            if (nameLen > 0) input.readFully(nameBytes)
            val attrName = String(nameBytes, StandardCharsets.UTF_8)

            val valueLen = input.readUnsignedShort()
            val valueBytes = ByteArray(valueLen)
            if (valueLen > 0) input.readFully(valueBytes)

            if (tag == IppTag.BEG_COLLECTION) {
                collectionDepth++
                continue
            }
            if (tag == IppTag.END_COLLECTION) {
                if (collectionDepth > 0) collectionDepth--
                continue
            }
            // Skip nested collection internals to keep attribute parsing clean and aligned
            if (collectionDepth > 0) {
                continue
            }

            if (attrName.isNotEmpty()) {
                currentAttrName = attrName
            }
            val targetName = currentAttrName ?: continue
            val group = currentGroup ?: continue

            val parsedValue = parseValue(tag, valueBytes)
            val attr = group.getOrPut(targetName) { IppAttribute(targetName) }
            attr.values.add(parsedValue)
        }

        return message
    }

    private fun parseValue(tag: Byte, bytes: ByteArray): IppValue {
        val din = DataInputStream(ByteArrayInputStream(bytes))
        return when (tag) {
            IppTag.INTEGER -> if (bytes.size == 4) IppValue.IntVal(din.readInt()) else IppValue.RawVal(tag, bytes)
            IppTag.ENUM -> if (bytes.size == 4) IppValue.EnumVal(din.readInt()) else IppValue.RawVal(tag, bytes)
            IppTag.BOOLEAN -> IppValue.BoolVal(bytes.isNotEmpty() && bytes[0].toInt() != 0)
            IppTag.RANGE_OF_INTEGER -> if (bytes.size == 8) {
                IppValue.RangeVal(din.readInt(), din.readInt())
            } else IppValue.RawVal(tag, bytes)
            IppTag.RESOLUTION -> if (bytes.size == 9) {
                IppValue.ResolutionVal(din.readInt(), din.readInt(), din.readByte())
            } else IppValue.RawVal(tag, bytes)
            IppTag.TEXT_WITHOUT_LANGUAGE,
            IppTag.NAME_WITHOUT_LANGUAGE,
            IppTag.KEYWORD,
            IppTag.URI,
            IppTag.URI_SCHEME,
            IppTag.CHARSET,
            IppTag.NATURAL_LANGUAGE,
            IppTag.MIME_MEDIA_TYPE -> IppValue.StringVal(tag, String(bytes, StandardCharsets.UTF_8))
            IppTag.TEXT_WITH_LANGUAGE,
            IppTag.NAME_WITH_LANGUAGE -> {
                // Format: [2-byte langLen][lang][2-byte textLen][text]
                if (bytes.size >= 4) {
                    val langLen = din.readUnsignedShort()
                    if (langLen + 4 <= bytes.size) {
                        din.skipBytes(langLen)
                        val textLen = din.readUnsignedShort()
                        if (textLen <= din.available()) {
                            val textBytes = ByteArray(textLen)
                            din.readFully(textBytes)
                            return IppValue.StringVal(tag, String(textBytes, StandardCharsets.UTF_8))
                        }
                    }
                }
                IppValue.StringVal(tag, String(bytes, StandardCharsets.UTF_8))
            }
            else -> IppValue.RawVal(tag, bytes)
        }
    }
}
