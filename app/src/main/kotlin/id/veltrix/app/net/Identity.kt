package id.veltrix.app.net

import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/** Device identity: a non-exportable EC key in AndroidKeyStore with a self-signed certificate. */
object Identity {
    private const val ALIAS = "veltrix-identity"

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            if (!containsAlias(ALIAS)) {
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                    initialize(
                        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                            .setCertificateSubject(X500Principal("CN=Veltrix"))
                            .build(),
                    )
                    generateKeyPair()
                }
            }
        }
    }

    fun fingerprint(certificate: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(certificate)

    val ownFingerprint: ByteArray by lazy { fingerprint(keyStore.getCertificate(ALIAS).encoded) }

    fun peerFingerprint(socket: SSLSocket): ByteArray = fingerprint(socket.session.peerCertificates[0].encoded)

    /**
     * Peers are self-signed, so trust is not decided by a CA: a pinned fingerprint must match, otherwise
     * the pairing code comparison authenticates the certificate before any input is accepted.
     */
    fun context(pin: String? = null): SSLContext {
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        keys.init(keyStore, null)
        @SuppressLint("CustomX509TrustManager")
        val trust = object : X509TrustManager {
            private fun check(chain: Array<out X509Certificate>?) {
                val cert = chain?.firstOrNull() ?: throw CertificateException("no certificate")
                cert.verify(cert.publicKey)
                if (pin != null && fingerprint(cert.encoded).hex() != pin) throw CertificateException("fingerprint mismatch")
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLSv1.3").apply { init(keys.keyManagers, arrayOf(trust), null) }
    }
}
