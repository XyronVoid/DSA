package com.priyanshu.gallery

import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.priyanshu.gallery.ui.GalleryRoot

// FragmentActivity (not plain ComponentActivity) so the fingerprint prompt can attach to it.
class MainActivity : FragmentActivity() {

    private val vm: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { GalleryRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val action = i?.action ?: return
        val data = i.data ?: return
        if (action == Intent.ACTION_VIEW || action == MediaStore.ACTION_REVIEW ||
            action == "com.android.camera.action.REVIEW"
        ) {
            vm.openExternal(data, i.type)
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onStop() {
        super.onStop()
        vm.onAppStopped()
    }
}
