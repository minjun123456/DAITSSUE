package com.lcw.daissue.login

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.tasks.OnCompleteListener
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.lcw.daissue.MyApplication.Companion.auth
import com.lcw.daissue.MyApplication.Companion.db
import com.lcw.daissue.databinding.ActivitySignupBinding

class SignupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySignupBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySignupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.authHeader.btnBack.setOnClickListener { showLoginScreen(null) }

        binding.btnSignup.setOnClickListener {
            val name = binding.etName.text.toString().trim()
            val email = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString()
            val confirm = binding.etPasswordConfirm.text.toString()

            if (!validateSignup(name, email, password, confirm)) return@setOnClickListener
            binding.btnSignup.isEnabled = false     
            signup(name, email, password)
        }

        binding.tvGoLogin.setOnClickListener { showLoginScreen(null) }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun signup(name: String, email: String, password: String) {
        val task: Task<AuthResult> = auth.createUserWithEmailAndPassword(email, password)
        task.addOnCompleteListener(object : OnCompleteListener<AuthResult> {
            override fun onComplete(p0: Task<AuthResult>) {
                if (!p0.isSuccessful) {
                    showError(p0.exception)
                    binding.btnSignup.isEnabled = true
                    return
                }
                val user = auth.currentUser
                if (user == null) {
                    toast("회원가입에 실패했습니다.")
                    binding.btnSignup.isEnabled = true
                    return
                }
                saveUserInfo(user.uid, name, email)
            }
        })
    }

    private fun saveUserInfo(uid: String, name: String, email: String) {
        val userInfo = mapOf(
            "name" to name,
            "email" to email
        )
        db.collection("users")
            .document(uid)
            .set(userInfo)
            .addOnSuccessListener {
                sendVerifyMail(email)
            }
            .addOnFailureListener { e ->
                Log.w("SignupActivity", "회원정보 저장 실패", e)
                sendVerifyMail(email)
            }
    }


    private fun sendVerifyMail(email: String) {
        val user = auth.currentUser
        if (user == null) {
            showLoginScreen(email)
            return
        }
        user.sendEmailVerification().addOnCompleteListener {
            auth.signOut()

            if (it.isSuccessful) {
                toast("인증 메일을 보냈습니다. 메일 확인 후 로그인하세요.")
                showLoginScreen(email)
            } else {
                toast("인증 메일 보내기 실패")
                showError(it.exception)
                binding.btnSignup.isEnabled = true
            }
        }
    }

    private fun validateSignup(name: String, email: String, password: String, confirm: String): Boolean {
        if (name.isBlank()) { toast("이름을 입력하세요."); return false }
        if (email.isBlank()) { toast("아이디(이메일)를 입력하세요."); return false }
        if (password.length < 6) { toast("비밀번호는 6자 이상 입력하세요."); return false }
        if (password != confirm) { toast("비밀번호가 서로 다릅니다."); return false }
        return true
    }

    private fun showLoginScreen(email: String?) {
        val intent = Intent(this, MainActivity::class.java)
        if (email != null) intent.putExtra("email", email)
        startActivity(intent)
        finish()
    }

    private fun showError(e: Exception?) {
        toast(e?.localizedMessage ?: "알 수 없는 오류가 발생했습니다.")
    }

    private fun toast(msg: String) {
        Toast.makeText(baseContext, msg, Toast.LENGTH_SHORT).show()
    }
}