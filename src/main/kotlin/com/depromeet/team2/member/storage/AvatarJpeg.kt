package com.depromeet.team2.member.storage

import com.depromeet.team2.global.exception.CodeException
import com.depromeet.team2.global.exception.CommonErrorCode
import com.depromeet.team2.global.exception.InvalidRequestException
import com.depromeet.team2.member.exception.MemberUnsupportedAvatarFormatException
import org.springframework.web.multipart.MultipartFile
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream

object AvatarJpeg {
    fun sanitize(image: MultipartFile): ByteArray {
        if (image.size > MAX_BYTES) throw AvatarFileTooLargeException

        val decoded =
            try {
                readJpeg(image)
            } catch (_: IOException) {
                throw MemberUnsupportedAvatarFormatException
            }
        val rgb = BufferedImage(decoded.width, decoded.height, BufferedImage.TYPE_INT_RGB)
        val graphics = rgb.createGraphics()
        try {
            graphics.drawImage(decoded, 0, 0, null)
        } finally {
            graphics.dispose()
        }

        return ByteArrayOutputStream().use { bytes ->
            MemoryCacheImageOutputStream(bytes).use { output ->
                check(ImageIO.write(rgb, "jpeg", output)) { "JPEG encoder is unavailable" }
            }
            bytes.toByteArray()
        }
    }

    private fun readJpeg(image: MultipartFile): BufferedImage =
        image.inputStream.use { stream ->
            MemoryCacheImageInputStream(stream).use { input ->
                val reader = ImageIO.getImageReadersByFormatName("JPEG").next()
                try {
                    input.mark()
                    val isJpeg = input.readUnsignedShort() == JPEG_SIGNATURE
                    input.reset()
                    if (!isJpeg) throw MemberUnsupportedAvatarFormatException

                    var decodeWarning = false
                    reader.addIIOReadWarningListener { _, _ -> decodeWarning = true }
                    reader.setInput(input, true, true)
                    if (maxOf(reader.getWidth(0), reader.getHeight(0)) > MAX_EDGE) {
                        throw InvalidRequestException("image", "이미지의 긴 변이 1,024px 이하여야 합니다.")
                    }
                    val decoded = reader.read(0)
                    if (decodeWarning) throw MemberUnsupportedAvatarFormatException
                    decoded
                } finally {
                    reader.dispose()
                }
            }
        }

    private const val MAX_BYTES = 5L * 1024 * 1024
    private const val MAX_EDGE = 1024
    private const val JPEG_SIGNATURE = 0xFFD8
}

private object AvatarFileTooLargeException : CodeException(CommonErrorCode.COMMON_PAYLOAD_TOO_LARGE)
