package com.phasma.volume

import com.phasma.volume.diagnostic.auteurs
import com.phasma.volume.diagnostic.capturesDevant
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

    // Relevé sur le même téléphone le 2026-12-31 : deux captures d'OpenDesk, notre règle, puis une autre capture.
    private val melanges = """
         Audio Policy Mix:
          Audio Policy Mix 1 (0xb400006e4708c1f0):
          - mix type: MIX_TYPE_PLAYERS
          - Route Flags: MIX_ROUTE_FLAG_LOOP_BACK
          - device type: AUDIO_DEVICE_OUT_REMOTE_SUBMIX
          - device address: -277991447:ap:71mixp:0
          Audio Policy Mix 2 (0xb400006e47091190):
          - mix type: MIX_TYPE_PLAYERS
          - Route Flags: MIX_ROUTE_FLAG_RENDER|MIX_ROUTE_FLAG_LOOP_BACK
          - device address: -267955851:ap:72mixp:0
          Audio Policy Mix 3 (0xb400006e4708d1b0):
          - Route Flags: MIX_ROUTE_FLAG_LOOP_BACK
          - device address: -56801663:ap:77mixp:0
          Audio Policy Mix 4 (0xb400006e4708e410):
          - Route Flags: MIX_ROUTE_FLAG_RENDER
          - device type: AUDIO_DEVICE_OUT_SPEAKER
          - device address: 
          Audio Policy Mix 5 (0xb400006e4708e170):
          - Route Flags: MIX_ROUTE_FLAG_LOOP_BACK
          - device address: -164549992:ap:78mixp:0
    """.trimIndent()

    @Test
    fun `seules les captures passees avant notre regle genent`() {
        assertEquals(listOf("-277991447:ap:71", "-56801663:ap:77"), capturesDevant(melanges))
        assertEquals(emptyList<String>(), capturesDevant(rapport))
    }

    @Test
    fun `auteurs des captures, seulement dans le compte shell`() {
        val journal = """
            12-31 18:50:27:702 registerAudioPolicy for android.os.BinderProxy@18a4cf4 u/pid:2000/23676 with config:reg:1561981163:ap:74 Mix:0-Typ:p-Rul:2
            12-31 18:56:29:156 registerAudioPolicy for android.os.BinderProxy@130d167 u/pid:2000/9721 with config:reg:-56801663:ap:77 Mix:0-Typ:p-Rul:3
            12-31 18:56:29:156 registerAudioPolicy for android.os.BinderProxy@130d167 u/pid:1000/2752 with config:reg:-277991447:ap:71 Mix:0-Typ:p-Rul:3
        """.trimIndent()
        assertEquals(setOf(9721), auteurs(capturesDevant(melanges), journal, 2000))
    }

    @Test
    fun `rapport d'une autre forme`() {
        assertEquals("", decrireCanaux("Permission Denial"))
    }
}
