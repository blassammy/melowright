package com.versucher.melowright

import android.content.Context
import android.os.Build
import android.sun.security.x509.*
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random

class Adb private constructor(c: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        api = Build.VERSION.SDK_INT
        val kf = File(c.filesDir, "adb.key")
        val cf = File(c.filesDir, "adb.crt")
        if (kf.exists() && cf.exists()) {
            key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(kf.readBytes()))
            cert = cf.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } else {
            val g = KeyPairGenerator.getInstance("RSA")
            g.initialize(2048)
            val pair = g.generateKeyPair()
            key = pair.private
            val alg = "SHA512withRSA"
            val name = X500Name("CN=melowright")
            val from = Date()
            val to = Date(from.time + 30L * 365 * 86400000)
            val ext = CertificateExtensions()
            ext.set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pair.public).identifier))
            ext.set("PrivateKeyUsage", PrivateKeyUsageExtension(from, to))
            val info = X509CertInfo()
            info.set("version", CertificateVersion(2))
            info.set("serialNumber", CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
            info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(alg)))
            info.set("subject", CertificateSubjectName(name))
            info.set("key", CertificateX509Key(pair.public))
            info.set("validity", CertificateValidity(from, to))
            info.set("issuer", CertificateIssuerName(name))
            info.set("extensions", ext)
            val x = X509CertImpl(info)
            x.sign(key, alg)
            cert = x
            kf.writeBytes(key.encoded)
            cf.writeBytes(x.encoded)
        }
    }

    override fun getPrivateKey() = key
    override fun getCertificate() = cert
    override fun getDeviceName() = "melowright"

    companion object {
        private var one: Adb? = null
        @Synchronized
        fun get(c: Context) = one ?: Adb(c.applicationContext).also { one = it }
    }
}
