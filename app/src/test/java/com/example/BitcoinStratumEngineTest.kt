package com.example

import com.example.mining.BitcoinStratumEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

class BitcoinStratumEngineTest {

    @Test
    fun verifyBlock125552HeaderHash() {
        // Real Bitcoin Mainnet Block #125552
        // Expected display hash: 00000000000000001e8d6829a8a21adc5d38d0a473b144b6765798e61f98bd1d
        val sha256 = MessageDigest.getInstance("SHA-256")
        val versionLE = BitcoinStratumEngine.hexToBytes("00000001").reversedArray()
        val stratumPrevHash = "ab02cd818b9e567ee21793cddef299feb29ad444a41b85b8000008a300000000"
        val merkleInternal = BitcoinStratumEngine.hexToBytes(
            "2b12fcf1b09288fcaff797d71e950e71ae42b91e8bdb2304758dfcffc2b620e3"
        ).reversedArray()
        val ntimeLE = BitcoinStratumEngine.hexToBytes("4dd7f5c7").reversedArray()
        val nbitsLE = BitcoinStratumEngine.hexToBytes("1a44b9f2").reversedArray()
        val nonce = 0x9546a142L

        val prevBytes = ByteArray(32).also { out ->
            val raw = BitcoinStratumEngine.hexToBytes(stratumPrevHash)
            var i = 0
            while (i + 3 < 32) {
                out[i] = raw[i + 3]
                out[i + 1] = raw[i + 2]
                out[i + 2] = raw[i + 1]
                out[i + 3] = raw[i]
                i += 4
            }
        }

        val header = ByteArray(80)
        System.arraycopy(versionLE, 0, header, 0, 4)
        System.arraycopy(prevBytes, 0, header, 4, 32)
        System.arraycopy(merkleInternal, 0, header, 36, 32)
        System.arraycopy(ntimeLE, 0, header, 68, 4)
        System.arraycopy(nbitsLE, 0, header, 72, 4)
        header[76] = (nonce and 0xFFL).toByte()
        header[77] = ((nonce ushr 8) and 0xFFL).toByte()
        header[78] = ((nonce ushr 16) and 0xFFL).toByte()
        header[79] = ((nonce ushr 24) and 0xFFL).toByte()

        val h1 = sha256.digest(header)
        sha256.reset()
        val h2 = sha256.digest(h1)
        val displayHash = h2.reversedArray().joinToString("") { "%02x".format(it) }
        assertEquals(
            "00000000000000001e8d6829a8a21adc5d38d0a473b144b6765798e61f98bd1d",
            displayHash
        )
    }
}
