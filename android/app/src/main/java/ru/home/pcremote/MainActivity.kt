package ru.home.pcremote

import android.nfc.NfcAdapter
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ru.home.pcremote.net.RemoteClient
import ru.home.pcremote.ui.AppLock
import ru.home.pcremote.ui.ConnectScreen
import ru.home.pcremote.ui.ControlScreen
import ru.home.pcremote.ui.PCRemoteTheme

class MainActivity : AppCompatActivity() {
    private val vm: RemoteViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings by vm.settings.collectAsState()
            PCRemoteTheme(theme = settings.theme, photoBackground = settings.photoBackground) {
                val connections by vm.connections.collectAsState()
                val state by vm.state.collectAsState()
                AppLock(hasSavedConnections = connections.isNotEmpty()) {
                    if (state == RemoteClient.State.CONNECTED) {
                        ControlScreen(vm)
                    } else {
                        ConnectScreen(vm)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = NfcAdapter.getDefaultAdapter(this)
        nfcAdapter = adapter
        if (adapter != null) {
            adapter.enableReaderMode(
                this,
                { tag ->
                    val id = tag.id.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    runOnUiThread { vm.onTagRead(id) }
                },
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,
                null,
            )
        }
    }

    override fun onPause() {
        nfcAdapter?.disableReaderMode(this)
        nfcAdapter = null
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (vm.settings.value.volumeButtons && vm.state.value == RemoteClient.State.CONNECTED) {
                vm.scroll(if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) -2f else 2f)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
