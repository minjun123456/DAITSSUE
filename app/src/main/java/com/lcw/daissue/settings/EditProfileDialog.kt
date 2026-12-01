package com.lcw.daissue.settings

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.lcw.daissue.daitssueDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.SetOptions
import com.lcw.daissue.MyApplication.Companion.db
import com.lcw.daissue.databinding.DialogChangeNameBinding
import com.lcw.daissue.social.SocialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal class EditProfileDialog : DialogFragment() {
    private var binding: DialogChangeNameBinding? = null
    private var pendingPhoto: ByteArray? = null
    private var loaded = false
    private var loadingPhoto = false
    private var saving = false
    private var owner: String? = null

    private val selectPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia(), ::readSelectedPhoto)
    private val selectPhotoFile = registerForActivityResult(ActivityResultContracts.OpenDocument(), ::readSelectedPhoto)

    private fun readSelectedPhoto(uri: Uri?) {
        if (uri == null || binding == null || saving) return
        val resolver = requireContext().applicationContext.contentResolver
        loadingPhoto = true
        showStatus("사진을 불러오는 중…")
        updateControls()
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    ProfilePhoto.prepare(resolver, uri)
                } catch (_: IOException) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
            if (binding == null) return@launch
            loadingPhoto = false
            if (bytes != null) {
                pendingPhoto = bytes
                showPhoto(bytes)
                showStatus("")
            } else showStatus("사진을 열 수 없어요. 다른 사진을 선택해 주세요.")
            updateControls()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val screen = DialogChangeNameBinding.inflate(layoutInflater)
        binding = screen
        owner = SocialStore.uid()
        if (savedInstanceState?.getString("owner") == owner) pendingPhoto = savedInstanceState?.getByteArray("pendingPhoto")
        val user = owner
        screen.btnCancel.setOnClickListener { dismiss() }
        screen.btnChoosePhoto.setOnClickListener {
            showStatus("")
            if (!launchPicker { selectPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } &&
                !launchPicker { selectPhotoFile.launch(arrayOf("image/*")) }
            ) {
                showStatus("이 기기에서 사진 선택 앱을 열 수 없어요.")
            }
        }
        screen.btnSave.setOnClickListener { save() }
        updateControls()
        if (user != null) {
            showStatus("프로필을 불러오는 중…")
            db.collection("users").document(user).get().addOnCompleteListener { task ->
                if (binding !== screen || SocialStore.uid() != user) return@addOnCompleteListener
                if (!task.isSuccessful) {
                    showStatus("프로필을 불러오지 못했어요. 다시 열어 주세요.")
                    return@addOnCompleteListener
                }
                val profile = task.result
                val savedDraft = savedInstanceState?.getString("name")
                screen.etNewName.setText(savedDraft ?: profile.getString("name")?.takeIf { it.isNotBlank() } ?: "회원")
                showPhoto(pendingPhoto ?: profile.getBlob(ProfilePhoto.FIELD)?.toBytes())
                loaded = true
                showStatus("")
                updateControls()
            }
        } else showStatus("로그인 후 이용할 수 있어요.")

        return daitssueDialog(requireContext()).setView(screen.root).create().apply {
            window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
    }

    private inline fun launchPicker(launch: () -> Unit): Boolean {
        return try {
            launch()
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun save() {
        val screen = binding ?: return
        val user = owner ?: return
        if (!loaded || loadingPhoto || saving || SocialStore.uid() != user) return
        val name = screen.etNewName.text.toString().trim()
        if (name.isBlank()) {
            screen.etNewName.error = "표시 이름을 입력해 주세요."
            return
        }
        val changes = mutableMapOf<String, Any>("name" to name)
        com.lcw.daissue.MyApplication.auth.currentUser?.email?.let { changes["email"] = it }
        pendingPhoto?.let { changes[ProfilePhoto.FIELD] = Blob.fromBytes(it) }
        saving = true
        showStatus("프로필을 저장하는 중…")
        updateControls()
        db.collection("users").document(user).set(changes, SetOptions.merge()).addOnCompleteListener { task ->
            if (binding !== screen || SocialStore.uid() != user) return@addOnCompleteListener
            saving = false
            if (task.isSuccessful) {
                parentFragmentManager.setFragmentResult(SAVED, bundleOf())
                dismissAllowingStateLoss()
            } else {
                showStatus("프로필을 저장하지 못했어요. 다시 시도해 주세요.")
                updateControls()
            }
        }
    }

    private fun showPhoto(bytes: ByteArray?) {
        val bitmap = ProfilePhoto.decode(bytes)
        binding?.profilePreview?.apply {
            clipToOutline = true
            setImageBitmap(bitmap)
            visibility = if (bitmap == null) View.GONE else View.VISIBLE
        }
    }

    private fun showStatus(message: String) {
        binding?.profileStatus?.apply {
            text = message
            visibility = if (message.isBlank()) View.GONE else View.VISIBLE
        }
    }

    private fun updateControls() {
        val editable = loaded && !saving
        binding?.apply {
            etNewName.isEnabled = editable
            btnChoosePhoto.isEnabled = editable && !loadingPhoto
            btnSave.isEnabled = editable && !loadingPhoto
            btnCancel.text = if (saving) "닫기" else "취소"
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("owner", owner)
        if (loaded) outState.putString("name", binding?.etNewName?.text?.toString())
        outState.putByteArray("pendingPhoto", pendingPhoto)
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "profile_editor"
        const val SAVED = "profile_saved"
    }
}

