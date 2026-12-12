package ru.home.pcremote.net

import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** Доверяет только сертификату с ожидаемым SHA-256 отпечатком. */
class PinnedTrustManager(private val expectedFingerprint: String?) : X509TrustManager {
    var seenFingerprint: String = ""
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        val cert = chain.firstOrNull() ?: throw CertificateException("Сервер не прислал сертификат")
        val actual = MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        seenFingerprint = actual
        if (!expectedFingerprint.isNullOrBlank() && !expectedFingerprint.equals(actual, ignoreCase = true)) {
            throw CertificateException("Сертификат не совпадает с QR-кодом. Возможно, это другой компьютер.")
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
}
