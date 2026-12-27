package com.depromeet.team2.member.storage

import com.depromeet.team2.global.exception.InvalidRequestException
import com.depromeet.team2.member.exception.MemberUnsupportedAvatarFormatException
import java.io.IOException
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

object AvatarJpeg {
    const val MAX_HEADER_BYTES = 64 * 1024
    private const val MAX_EDGE = 1024
    private const val JPEG_SIGNATURE = 0xFFD8

    fun validateHeader(header: ByteArray) {
        try {
            MemoryCacheImageInputStream(header.inputStream()).use { input ->
                input.mark()
                if (input.readUnsignedShort() != JPEG_SIGNATURE) throw MemberUnsupportedAvatarFormatException
                input.reset()

                val reader = ImageIO.getImageReadersByFormatName("JPEG").next()
                try {
                    reader.setInput(input, true, true)
                    if (maxOf(reader.getWidth(0), reader.getHeight(0)) > MAX_EDGE) {
                        throw InvalidRequestException("image", "이미지의 긴 변이 1,024px 이하여야 합니다.")
                    }
                } finally {
                    reader.dispose()
                }
            }
        } catch (_: IOException) {
            throw MemberUnsupportedAvatarFormatException
        }
    }
}
