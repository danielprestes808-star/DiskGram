package com.drdisagree.diskgram.desktop.crypto

import com.drdisagree.diskgram.core.crypto.CredentialCipher
import com.sun.jna.platform.win32.Crypt32Util

/** Tied to the signed-in OS user. */
class DpapiCredentialCipher : CredentialCipher {

    override fun encrypt(plaintext: ByteArray): ByteArray =
        Crypt32Util.cryptProtectData(plaintext)

    override fun decrypt(ciphertext: ByteArray): ByteArray =
        Crypt32Util.cryptUnprotectData(ciphertext)
}
