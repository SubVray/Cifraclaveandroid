package com.cifraclave.android.crypto

import com.cifraclave.android.data.PasskeyRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPrivateKeySpec

/**
 * Native Android FIDO2 / WebAuthn ECDSA P-256 (COSE ES256 / alg -7) Engine.
 * Fully interoperable with Passkeys generated in CifraClave Web and Chrome/Edge Extension.
 */
object PasskeyCrypto {
    private val secureRandom = SecureRandom()

    data class CreatedPasskeyBundle(
        val record: PasskeyRecord,
        val registrationResponseJson: String
    )

    data class SignedAssertionBundle(
        val nextSignCount: Int,
        val authenticationResponseJson: String
    )

    private fun BigInteger.toUnsignedFixedBytes(length: Int): ByteArray {
        val raw = this.toByteArray()
        val out = ByteArray(length)
        val srcPos = if (raw.size > length) raw.size - length else 0
        val copyLen = minOf(raw.size, length)
        val destPos = length - copyLen
        System.arraycopy(raw, srcPos, out, destPos, copyLen)
        return out
    }

    private fun cborUint(major: Int, value: Int): ByteArray {
        return when {
            value < 24 -> byteArrayOf(((major shl 5) or value).toByte())
            value < 256 -> byteArrayOf(((major shl 5) or 24).toByte(), value.toByte())
            value < 65536 -> byteArrayOf(
                ((major shl 5) or 25).toByte(),
                ((value shr 8) and 0xff).toByte(),
                (value and 0xff).toByte()
            )
            else -> byteArrayOf(
                ((major shl 5) or 26).toByte(),
                ((value ushr 24) and 0xff).toByte(),
                ((value ushr 16) and 0xff).toByte(),
                ((value ushr 8) and 0xff).toByte(),
                (value and 0xff).toByte()
            )
        }
    }

    private fun cborInt(n: Int): ByteArray =
        if (n >= 0) cborUint(0, n) else cborUint(1, -1 - n)

    private fun cborBytes(bytes: ByteArray): ByteArray =
        cborUint(2, bytes.size) + bytes

    private fun cborText(text: String): ByteArray {
        val b = text.toByteArray(Charsets.UTF_8)
        return cborUint(3, b.size) + b
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return out.toByteArray()
    }

    private fun getP256Spec(): ECParameterSpec {
        val params = AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        return params.getParameterSpec(ECParameterSpec::class.java)
    }

    fun generateSoftwarePasskey(
        rpId: String,
        rpName: String,
        serviceUrl: String,
        username: String,
        userDisplayName: String,
        userHandleB64u: String? = null,
        challengeB64u: String? = null,
        originForClientData: String? = null
    ): CreatedPasskeyBundle {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()

        val pub = kp.public as ECPublicKey
        val priv = kp.private as ECPrivateKey

        val xBytes = pub.w.affineX.toUnsignedFixedBytes(32)
        val yBytes = pub.w.affineY.toUnsignedFixedBytes(32)
        val dBytes = priv.s.toUnsignedFixedBytes(32)

        val jwkJson = buildJsonObject {
            put("kty", "EC")
            put("crv", "P-256")
            put("x", CryptoEngine.bytesToBase64Url(xBytes))
            put("y", CryptoEngine.bytesToBase64Url(yBytes))
            put("d", CryptoEngine.bytesToBase64Url(dBytes))
            put("ext", true)
        }.toString()

        val credBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val handleB64u = userHandleB64u ?: ByteArray(16).let {
            secureRandom.nextBytes(it)
            CryptoEngine.bytesToBase64Url(it)
        }
        val credentialId = CryptoEngine.bytesToBase64Url(credBytes)
        val spkiB64u = CryptoEngine.bytesToBase64Url(pub.encoded)

        // COSE_Key EC2 P-256 ES256 (-7)
        val coseKey = concat(
            cborUint(5, 5),
            cborInt(1), cborInt(2),
            cborInt(3), cborInt(-7),
            cborInt(-1), cborInt(1),
            cborInt(-2), cborBytes(xBytes),
            cborInt(-3), cborBytes(yBytes)
        )

        val rpIdHash = CryptoEngine.sha256(rpId.toByteArray(Charsets.UTF_8))
        val flags = byteArrayOf(0x5d) // UP | UV | BE | BS | AT
        val signCount = byteArrayOf(0, 0, 0, 0)
        val aaguid = ByteArray(16)
        val credLen = byteArrayOf(((credBytes.size shr 8) and 0xff).toByte(), (credBytes.size and 0xff).toByte())
        val authData = concat(rpIdHash, flags, signCount, aaguid, credLen, credBytes, coseKey)

        val attestationObject = concat(
            cborUint(5, 3),
            cborText("fmt"), cborText("none"),
            cborText("attStmt"), cborUint(5, 0),
            cborText("authData"), cborBytes(authData)
        )

        val clientDataJson = buildJsonObject {
            put("type", "webauthn.create")
            put("challenge", challengeB64u ?: "")
            put("origin", originForClientData ?: serviceUrl)
            put("crossOrigin", false)
        }.toString()

        val responseJson = buildJsonObject {
            put("id", credentialId)
            put("rawId", credentialId)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", buildJsonObject {})
            put("response", buildJsonObject {
                put("clientDataJSON", CryptoEngine.bytesToBase64Url(clientDataJson.toByteArray(Charsets.UTF_8)))
                put("attestationObject", CryptoEngine.bytesToBase64Url(attestationObject))
                put("authenticatorData", CryptoEngine.bytesToBase64Url(authData))
                put("publicKey", spkiB64u)
                put("publicKeyAlgorithm", -7)
                put("transports", buildJsonArray {
                    add("internal")
                    add("hybrid")
                })
            })
        }.toString()

        val record = PasskeyRecord(
            id = "pk-" + CryptoEngine.generateRandomHex(8),
            rpId = rpId,
            rpName = rpName.ifBlank { rpId },
            serviceUrl = serviceUrl,
            username = username,
            userDisplayName = userDisplayName.ifBlank { username },
            userHandle = handleB64u,
            credentialId = credentialId,
            publicKeySpki = spkiB64u,
            privateJwk = jwkJson,
            algorithm = -7,
            signCount = 0,
            transports = "internal,hybrid",
            origin = "android-app",
            isFavorite = false
        )

        return CreatedPasskeyBundle(record = record, registrationResponseJson = responseJson)
    }

    fun signAssertion(
        passkey: PasskeyRecord,
        challengeB64u: String,
        origin: String,
        clientDataHashOverride: ByteArray? = null
    ): SignedAssertionBundle {
        val jwkObj = Json.parseToJsonElement(passkey.privateJwk) as JsonObject
        val dB64u = jwkObj["d"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Clave privada JWK inválida.")
        val dBigInt = BigInteger(1, CryptoEngine.base64UrlToBytes(dB64u))

        val keyFactory = KeyFactory.getInstance("EC")
        val privateKey = keyFactory.generatePrivate(ECPrivateKeySpec(dBigInt, getP256Spec())) as ECPrivateKey

        val nextCount = passkey.signCount + 1
        val rpIdHash = CryptoEngine.sha256(passkey.rpId.toByteArray(Charsets.UTF_8))
        val authData = ByteArray(37)
        System.arraycopy(rpIdHash, 0, authData, 0, 32)
        authData[32] = 0x1d // UP | UV | BE | BS
        ByteBuffer.wrap(authData, 33, 4).putInt(nextCount)

        val clientDataJson = buildJsonObject {
            put("type", "webauthn.get")
            put("challenge", challengeB64u)
            put("origin", origin)
            put("crossOrigin", false)
        }.toString()
        val clientDataBytes = clientDataJson.toByteArray(Charsets.UTF_8)
        val clientDataHash = clientDataHashOverride ?: CryptoEngine.sha256(clientDataBytes)

        val signedPayload = concat(authData, clientDataHash)
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(privateKey, secureRandom)
        sig.update(signedPayload)
        val derSignature = sig.sign()

        val responseJson = buildJsonObject {
            put("id", passkey.credentialId)
            put("rawId", passkey.credentialId)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("clientExtensionResults", buildJsonObject {})
            put("response", buildJsonObject {
                put("clientDataJSON", CryptoEngine.bytesToBase64Url(clientDataBytes))
                put("authenticatorData", CryptoEngine.bytesToBase64Url(authData))
                put("signature", CryptoEngine.bytesToBase64Url(derSignature))
                put("userHandle", passkey.userHandle)
            })
        }.toString()

        return SignedAssertionBundle(
            nextSignCount = nextCount,
            authenticationResponseJson = responseJson
        )
    }
}
