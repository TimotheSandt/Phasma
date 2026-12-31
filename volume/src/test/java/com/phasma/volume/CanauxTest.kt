package com.phasma.volume

import com.phasma.volume.diagnostic.capturesConcurrentes
import com.phasma.volume.diagnostic.decrireCanaux
import org.junit.Assert.assertEquals
import org.junit.Test

class CanauxTest {
    // Extrait du Nothing Phone (3a), Android 17, adresse Bluetooth remplacée.
    private val rapport = """
         Outputs (8):
          1. Port ID: 1; I/O handle: 13; IOProfile name:primary output; Latency: 61; 0x0006 (AUDIO_OUTPUT_FLAG_PRIMARY|AUDIO_OUTPUT_FLAG_FAST)
             AUDIO_FORMAT_PCM_16_BIT; 48000; Channel mask: 0x3
             Devices: {AUDIO_DEVICE_OUT_SPEAKER, @:}
             Global active count: 1
          2. Port ID: 5; I/O handle: 21; IOProfile name:haptics output; Latency: 63; 0x0000 (AUDIO_OUTPUT_FLAG_NONE)
             Devices: {AUDIO_DEVICE_OUT_SPEAKER, @:}
             Global active count: 0
          3. Port ID: 7; I/O handle: 29; IOProfile name:deep_buffer; Latency: 109; 0x0008 (AUDIO_OUTPUT_FLAG_DEEP_BUFFER)
             Devices: {AUDIO_DEVICE_OUT_BLUETOOTH_A2DP, @:00:11:22:33:44:55}
             Global active count: 1
    """.trimIndent()

    @Test
    fun `seuls les canaux qui jouent sont gardes, sans adresse`() {
        assertEquals("primary output vers SPEAKER, deep_buffer vers BLUETOOTH_A2DP", decrireCanaux(rapport))
    }

    @Test
    fun `captures d'autres applis, vues sur le Nothing Phone (3a)`() {
        val melanges = """
             Audio Policy Mix:
              Audio Policy Mix 1 (0xb400007c51dbc630):
              - mix type: MIX_TYPE_PLAYERS
              - Route Flags: MIX_ROUTE_FLAG_LOOP_BACK
              Audio Policy Mix 2 (0xb400007c51dbc1d0):
              - mix type: MIX_TYPE_PLAYERS
              - Route Flags: MIX_ROUTE_FLAG_RENDER|MIX_ROUTE_FLAG_LOOP_BACK
              Audio Policy Mix 3 (0xb400007c51db8e30):
              - mix type: MIX_TYPE_PLAYERS
              - Route Flags: MIX_ROUTE_FLAG_LOOP_BACK
        """.trimIndent()
        assertEquals(2, capturesConcurrentes(melanges))
        assertEquals(0, capturesConcurrentes(rapport))
    }

    @Test
    fun `rapport d'une autre forme`() {
        assertEquals("", decrireCanaux("Permission Denial"))
    }
}
