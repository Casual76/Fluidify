package dev.lelonio.square.data.wrapped

import java.io.ByteArrayOutputStream

/** A small protobuf writer, for Wrapped answers in the feed's own shape. Test data only. */
internal class WrappedProto {
    private val out = ByteArrayOutputStream()

    private fun varint(value: Long) {
        var v = value
        while (v >= 0x80 || v < 0) {
            out.write(((v and 0x7f) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    fun number(field: Int, value: Long) = apply {
        varint((field.toLong() shl 3) or 0)
        varint(value)
    }

    fun bytes(field: Int, value: ByteArray) = apply {
        varint((field.toLong() shl 3) or 2)
        varint(value.size.toLong())
        out.write(value)
    }

    fun text(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))
    fun message(field: Int, value: WrappedProto) = bytes(field, value.build())
    fun build(): ByteArray = out.toByteArray()

    companion object {
        fun line(text: String, style: Int, color: String? = null) = WrappedProto()
            .text(1, text)
            .apply { if (color != null) text(2, color) }
            .number(9, style.toLong())

        fun story(id: String, kind: Int, content: WrappedProto, title: String = "", ground: String? = null): WrappedProto {
            val scene = WrappedProto()
                .text(3, title)
                .apply { if (ground != null) text(4, ground) }
                .message(2026, WrappedProto().message(kind, content))
            val layout = WrappedProto().text(1, id).message(6, scene)
            return WrappedProto()
                .text(1, "type.googleapis.com/spotify.wrapped.v1.WrappedLayout")
                .message(2, layout)
        }

        fun feed(vararg items: WrappedProto) = WrappedProto().apply { items.forEach { message(2, it) } }.build()

        /**
         * An answer of one story about [year] (invented words), with its pictures at an address
         * that names the year as Spotify's do; [year] null names none.
         */
        fun yearFeed(year: Int?): ByteArray {
            val content = WrappedProto()
                .message(1, line("I tuoi minuti di ascolto", style = 5, color = "#FFC4F2"))
                .apply {
                    if (year != null) {
                        message(2, WrappedProto().text(1, "https://campaigns-service.example.invalid/wrapped-$year/images/grain.webp"))
                    }
                }
            return feed(story("minutes", 21, content.number(1, 1234)))
        }
    }
}
