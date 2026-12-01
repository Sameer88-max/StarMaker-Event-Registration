
package com.starmaker.eventregistration

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var functions: FirebaseFunctions
    private lateinit var googleClient: GoogleSignInClient

    private val googleRequestCode = 7001
    private var pendingName = ""
    private var savedProfileId = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        functions = FirebaseFunctions.getInstance("us-central1")

        val googleOptions = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()

        googleClient = GoogleSignIn.getClient(this, googleOptions)

        if (auth.currentUser != null) {
            saveUser()
        } else {
            showLogin()
        }
    }

    // ---------------- LOGIN SCREEN ----------------

    private fun showLogin() {
        val layout = createLayout()

        layout.addView(title("StarMaker Event Registration"))
        layout.addView(label("Welcome! Login or create your account."))

        val nameField = editText("Full Name")
        val emailField = editText(
            "Email Address",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        )
        val passwordField = editText(
            "Password",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )

        layout.addView(nameField)
        layout.addView(emailField)
        layout.addView(passwordField)

        layout.addView(actionButton("LOGIN") {
            val email = emailField.text.toString().trim()
            val password = passwordField.text.toString()

            if (email.isBlank() || password.isBlank()) {
                toast("Enter email and password")
                return@actionButton
            }

            setBusy(layout, true)

            auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener {
                    pendingName = ""
                    saveUser()
                }
                .addOnFailureListener {
                    setBusy(layout, false)
                    toast(it.message ?: "Login failed")
                }
        })

        layout.addView(actionButton("CREATE NEW ACCOUNT") {
            val name = nameField.text.toString().trim()
            val email = emailField.text.toString().trim()
            val password = passwordField.text.toString()

            if (name.isBlank() || email.isBlank() || password.isBlank()) {
                toast("Enter name, email and password")
                return@actionButton
            }

            if (password.length < 6) {
                toast("Password must contain at least 6 characters")
                return@actionButton
            }

            setBusy(layout, true)
            pendingName = name

            auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener {
                    saveUser()
                }
                .addOnFailureListener {
                    setBusy(layout, false)
                    toast(it.message ?: "Account creation failed")
                }
        })

        layout.addView(actionButton("FORGOT PASSWORD?") {
            val email = emailField.text.toString().trim()

            if (email.isBlank()) {
                toast("Enter your email address first")
                return@actionButton
            }

            auth.sendPasswordResetEmail(email)
                .addOnSuccessListener {
                    toast("Password reset email sent")
                }
                .addOnFailureListener {
                    toast(it.message ?: "Unable to send reset email")
                }
        })

        layout.addView(label("OR"))
        layout.addView(actionButton("CONTINUE WITH GOOGLE") {
            val clientId = getString(R.string.default_web_client_id)

            if (clientId.isBlank() || clientId.startsWith("YOUR_")) {
                toast("Google Sign-In Web Client ID is not configured")
                return@actionButton
            }

            startActivityForResult(
                googleClient.signInIntent,
                googleRequestCode
            )
        })

        setContentView(makeScroll(layout))
    }

    // ---------------- GOOGLE LOGIN ----------------

    @Deprecated("Google Sign-In result callback")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != googleRequestCode) return

        if (resultCode != Activity.RESULT_OK) {
            toast("Google Sign-In cancelled")
            return
        }

        try {
            val account = GoogleSignIn
                .getSignedInAccountFromIntent(data)
                .getResult(ApiException::class.java)

            val token = account.idToken

            if (token.isNullOrBlank()) {
                toast("Google ID token missing. Check Firebase configuration.")
                return
            }

            val credential = GoogleAuthProvider.getCredential(token, null)

            auth.signInWithCredential(credential)
                .addOnSuccessListener {
                    pendingName = account.displayName ?: ""
                    saveUser()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Google login failed")
                }

        } catch (error: Exception) {
            toast(error.message ?: "Google login error")
        }
    }

    // ---------------- SAVE USER ----------------

    private fun saveUser() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val userName = when {
            pendingName.isNotBlank() -> pendingName
            !user.displayName.isNullOrBlank() -> user.displayName!!
            else -> user.email?.substringBefore("@") ?: "User"
        }

        val userData = hashMapOf(
            "uid" to user.uid,
            "name" to userName,
            "email" to (user.email ?: ""),
            "profileId" to "",
            "updatedAt" to System.currentTimeMillis()
        )

        db.collection("users")
            .document(user.uid)
            .set(userData, SetOptions.merge())
            .addOnSuccessListener {
                pendingName = ""
                loadSavedProfileAndShowHome()
            }
            .addOnFailureListener {
                toast(it.message ?: "User profile save failed")
                showHome()
            }
    }

    private fun loadSavedProfileAndShowHome() {
        val user = auth.currentUser ?: return showLogin()

        db.collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener { document ->
                savedProfileId = document.getString("profileId") ?: ""
                showHome()
            }
            .addOnFailureListener {
                savedProfileId = ""
                showHome()
            }
    }

    // ---------------- HOME SCREEN ----------------

    private fun showHome() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val layout = createLayout()

        layout.addView(title("STARMaker EVENTS"))
        layout.addView(label("Welcome ${user.displayName ?: user.email ?: "User"}"))
        layout.addView(label("Your StarMaker Profile"))

        val profileIdField = editText("StarMaker Profile ID Number")
        profileIdField.setText(savedProfileId)
        layout.addView(profileIdField)

        layout.addView(actionButton("SAVE PROFILE ID") {
            val profileId = profileIdField.text.toString().trim()

            if (profileId.isBlank()) {
                toast("Enter your StarMaker Profile ID")
                return@actionButton
            }

            db.collection("users")
                .document(user.uid)
                .set(
                    mapOf(
                        "profileId" to profileId,
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .addOnSuccessListener {
                    savedProfileId = profileId
                    toast("Profile ID saved successfully")
                }
                .addOnFailureListener {
                    toast(it.message ?: "Profile save failed")
                }
        })

        layout.addView(title("AVAILABLE EVENTS"))

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        layout.addView(eventList)

        eventList.addView(label("Loading events..."))

        db.collection("events")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->
                eventList.removeAllViews()

                if (result.isEmpty) {
                    eventList.addView(label("No published events available"))
                }

                for (event in result.documents) {
                    val eventId = event.id
                    val eventName = event.getString("title") ?: "Event"
                    val details = event.getString("details") ?: ""

                    val eventCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(12, 16, 12, 16)
                    }

                    eventCard.addView(title(eventName))

                    if (details.isNotBlank()) {
                        eventCard.addView(label(details))
                    }

                    eventCard.addView(actionButton("REGISTER NOW") {
                        showRegistration(eventId, eventName)
                    })

                    eventList.addView(eventCard)
                    eventList.addView(divider())
                }
            }
            .addOnFailureListener {
                eventList.removeAllViews()
                eventList.addView(label("Unable to load events. Please try again."))
                toast(it.message ?: "Event loading failed")
            }

        layout.addView(actionButton("REFRESH EVENTS") {
            showHome()
        })

        layout.addView(actionButton("LOGOUT") {
            auth.signOut()
            googleClient.signOut().addOnCompleteListener {
                savedProfileId = ""
                pendingName = ""
                showLogin()
            }
        })

        setContentView(makeScroll(layout))
    }

    // ---------------- REGISTRATION FORM ----------------

    private fun showRegistration(
        eventId: String,
        eventName: String
    ) {
        val layout = createLayout()

        layout.addView(title("EVENT REGISTRATION"))
        layout.addView(label("Selected Event: $eventName"))

        val nameField = editText("Full Name")
        val profileField = editText("StarMaker Profile ID")
        val categoryField = editText("Singer Category")
        val contactField = editText(
            "Contact Number (Optional)",
            InputType.TYPE_CLASS_PHONE
        )

        val user = auth.currentUser
        nameField.setText(
            user?.displayName ?: user?.email?.substringBefore("@") ?: ""
        )
        profileField.setText(savedProfileId)

        layout.addView(nameField)
        layout.addView(profileField)
        layout.addView(categoryField)
        layout.addView(contactField)

        val submitButton = actionButton("SUBMIT REGISTRATION") {
            val currentUser = auth.currentUser

            if (currentUser == null) {
                toast("Please login first")
                showLogin()
                return@actionButton
            }

            val applicantName = nameField.text.toString().trim()
            val applicantProfileId = profileField.text.toString().trim()
            val applicantCategory = categoryField.text.toString().trim()
            val applicantContact = contactField.text.toString().trim()

            if (applicantName.isBlank() || applicantProfileId.isBlank()) {
                toast("Full Name and Profile ID are required")
                return@actionButton
            }

            if (applicantName.length > 100 ||
                applicantProfileId.length > 50 ||
                applicantCategory.length > 60 ||
                applicantContact.length > 40
            ) {
                toast("Please check the length of your details")
                return@actionButton
            }

            val requestData = hashMapOf(
                "eventId" to eventId,
                "applicantName" to applicantName,
                "profileId" to applicantProfileId,
                "category" to applicantCategory,
                "contact" to applicantContact
            )

            submitButton.isEnabled = false
            submitButton.text = "SUBMITTING..."

            functions
                .getHttpsCallable("submitEventRegistration")
                .call(requestData)
                .addOnSuccessListener { result ->
                    val response = result.data as? Map<*, *>

                    val registrationNumber =
                        response?.get("registrationNumber") as? String

                    val confirmedEventName =
                        response?.get("eventName") as? String ?: eventName

                    if (registrationNumber.isNullOrBlank()) {
                        submitButton.isEnabled = true
                        submitButton.text = "SUBMIT REGISTRATION"
                        toast("Invalid server response")
                        return@addOnSuccessListener
                    }

                    savedProfileId = applicantProfileId

                    showReceipt(
                        registrationNumber,
                        confirmedEventName,
                        applicantName,
                        applicantProfileId,
                        applicantCategory
                    )
                }
                .addOnFailureListener { error ->
                    submitButton.isEnabled = true
                    submitButton.text = "SUBMIT REGISTRATION"
                    toast(error.message ?: "Registration failed")
                }
        }

        layout.addView(submitButton)

        layout.addView(actionButton("BACK TO HOME") {
            showHome()
        })

        setContentView(makeScroll(layout))
    }

    // ---------------- REGISTRATION RECEIPT ----------------

    private fun showReceipt(
        number: String,
        event: String,
        applicant: String,
        profile: String,
        category: String
    ) {
        val layout = createLayout()

        val date = SimpleDateFormat(
            "dd-MM-yyyy hh:mm a",
            Locale.getDefault()
        ).format(Date())

        layout.addView(title("REGISTRATION SUCCESSFUL"))
        layout.addView(label("STARMaker OFFICIAL EVENT"))
        layout.addView(divider())

        layout.addView(label("Registration No: $number"))
        layout.addView(label("Event: $event"))
        layout.addView(label("Name: $applicant"))
        layout.addView(label("Profile ID: $profile"))
        layout.addView(label("Category: ${category.ifBlank { "Not provided" }}"))
        layout.addView(label("Date: $date"))
        layout.addView(label("Status: SUBMITTED"))

        layout.addView(divider())
        layout.addView(label("Thank you for registering!"))

        layout.addView(actionButton("BACK TO HOME") {
            showHome()
        })

        setContentView(makeScroll(layout))
    }

    // ---------------- UI HELPERS ----------------

    private fun createLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun makeScroll(view: View): ScrollView {
        return ScrollView(this).apply {
            isFillViewport = true
            addView(view)
        }
    }

    private fun title(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }
    }

    private fun label(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 15f
            setPadding(0, 8, 0, 8)
        }
    }

    private fun editText(
        hintText: String,
        type: Int = InputType.TYPE_CLASS_TEXT
    ): EditText {
        return EditText(this).apply {
            hint = hintText
            inputType = type
            setSingleLine(true)
            textSize = 16f
            setPadding(16, 12, 16, 12)

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 12
            }
        }
    }

    private fun actionButton(
        buttonText: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = buttonText
            isAllCaps = false
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6
                bottomMargin = 6
            }
        }
    }

    private fun divider(): View {
        return View(this).apply {
            setBackgroundColor(0xFF888888.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            ).apply {
                topMargin = 12
                bottomMargin = 12
            }
        }
    }

    private fun setBusy(view: View, busy: Boolean) {
        view.isEnabled = !busy
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
