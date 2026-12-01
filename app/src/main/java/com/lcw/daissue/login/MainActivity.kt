package com.lcw.daissue.login

import com.lcw.daissue.daitssueDialog
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lcw.daissue.MyApplication.Companion.auth
import com.lcw.daissue.MyApplication.Companion.db
import com.lcw.daissue.R
import com.lcw.daissue.databinding.ActivityLoginBinding
import com.lcw.daissue.home.HomeActivity

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SHOW_LOGIN_SCREEN = "com.lcw.daissue.SHOW_LOGIN_SCREEN"
    }

    private var resetPending = false
    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.authHeader.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        intent.getStringExtra("email")?.let { binding.etId.setText(it) }
        val prefs = getSharedPreferences("login", MODE_PRIVATE)
        binding.cbAutoLogin.isChecked = prefs.getBoolean("autoLogin", false)

        if (auth.currentUser?.isEmailVerified == true &&
            !intent.getBooleanExtra(EXTRA_SHOW_LOGIN_SCREEN, false)) {
            showHomeScreen(null, showWelcome = false)
            return
        }

        binding.btnLogin.setOnClickListener {
            val email = binding.etId.text.toString().trim()
            val password = binding.etPassword.text.toString()
            if (email.isBlank() || password.isBlank()) {
                toast("이메일과 비밀번호를 입력해 주세요.")
                return@setOnClickListener
            }
            binding.btnLogin.isEnabled = false
            login(email, password)
        }

        binding.tvFindPassword.setOnClickListener {
            if (resetPending) return@setOnClickListener
            val email = binding.etId.text.toString().trim()
            if (email.isBlank()) {
                toast("이메일을 먼저 입력해 주세요.")
            } else {
                daitssueDialog(this)
                    .setTitle("비밀번호 재설정")
                    .setMessage("$email 주소로 비밀번호 재설정 메일을 보낼까요?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("메일 보내기") { _, _ ->
                        resetPending = true
                        binding.tvFindPassword.isEnabled = false
                        auth.sendPasswordResetEmail(email).addOnCompleteListener { result ->
                            resetPending = false
                            if (isDestroyed) return@addOnCompleteListener
                            binding.tvFindPassword.isEnabled = true
                            if (result.isSuccessful) toast("재설정 메일 발송을 요청했어요.")
                            else toast("재설정 요청에 실패했어요. 이메일과 인터넷 연결을 확인해 주세요.")
                        }
                    }.show()
            }
        }

        binding.tvSignUp.setOnClickListener {
            startActivity(Intent(this, SignupActivity::class.java))
            finish()
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun login(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password).addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                binding.btnLogin.isEnabled = true
                toast(task.exception?.localizedMessage ?: "로그인에 실패했습니다.")
                return@addOnCompleteListener
            }

            val user = auth.currentUser
            if (user == null) {
                binding.btnLogin.isEnabled = true
                toast("로그인 정보를 확인할 수 없어요.")
                return@addOnCompleteListener
            }
            if (!user.isEmailVerified) {
                auth.signOut()
                binding.btnLogin.isEnabled = true
                toast("이메일 인증 후 로그인해 주세요.")
                return@addOnCompleteListener
            }

            getSharedPreferences("login", MODE_PRIVATE).edit()
                .putBoolean("autoLogin", binding.cbAutoLogin.isChecked)
                .apply()
            loadUserAndGoHome(user.uid)
        }
    }

    private fun loadUserAndGoHome(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { snapshot ->
                if (!isFinishing) showHomeScreen(snapshot.toObject(User::class.java)?.name)
            }
            .addOnFailureListener { error ->
                Log.w("Daitssue", "회원 이름 조회 실패", error)
                if (!isFinishing) showHomeScreen(null)
            }
    }

    private fun showHomeScreen(name: String?, showWelcome: Boolean = true) {
        if (showWelcome) toast("${name ?: "회원"}님 환영합니다!")
        val intent = Intent(this, HomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
