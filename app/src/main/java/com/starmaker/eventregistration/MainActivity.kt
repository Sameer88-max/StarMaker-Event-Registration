
package com.starmaker.eventregistration

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient: com.google.android.gms.auth.api.signin.GoogleSignInClient

    private val googleRequestCode = 7001
    private var pendingName = ""
    private var savedName = ""
    private var savedProfileId = ""

    private val navy = Color.rgb(15, 23, 42)
    private val blue = Color.rgb(37, 99, 235)
    private val pale = Color.rgb(239, 246, 255)
    private val ink = Color.rgb(30, 41, 59)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        val options = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()

        googleClient = GoogleSignIn.getClient(this, options)

        if (auth.currentUser != null) {
            loadProfile()
        } else {
            showLogin()
        }
    }

    private fun showLogin() {
        val root = createLayout()

        root.addView(title("StarMaker Event Registration"))
        root.addView(label("Login or create your account to continue."))

        val name = editText("Full Name")
        val email = editText(
            "Email Address",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        )
        val password = editText(
            "Password",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )

        root.addView(name)
        root.addView(email)
        root.addView(password)

        root.addView(actionButton("LOGIN") {
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (e.isBlank() || p.isBlank()) {
                toast("Enter email and password")
                return@actionButton
            }

            auth.signInWithEmailAndPassword(e, p)
                .addOnSuccessListener {
                    pendingName = ""
                    loadProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Login failed")
                }
        })

        root.addView(actionButton("CREATE NEW ACCOUNT") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (n.isBlank() || e.isBlank() || p.length < 6) {
                toast("Enter name, valid email and password (minimum 6 characters)")
                return@actionButton
            }

            pendingName = n

            auth.createUserWithEmailAndPassword(e, p)
                .addOnSuccessListener {
                    saveUser()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Account creation failed")
                }
        })

        root.addView(actionButton("FORGOT PASSWORD") {
            val e = email.text.toString().trim()

            if (e.isBlank()) {
                toast("Enter your email address first")
                return@actionButton
            }

            auth.sendPasswordResetEmail(e)
                .addOnSuccessListener {
                    toast("Password reset email sent")
                }
                .addOnFailureListener {
                    toast(it.message ?: "Unable to send reset email")
                }
        })

        root.addView(label("OR"))

        root.addView(actionButton("CONTINUE WITH GOOGLE") {
            startActivityForResult(
                googleClient.signInIntent,
                googleRequestCode
            )
        })

        setContentView(makeScroll(root))
    }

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

        } catch (e: Exception) {
            toast(e.message ?: "Google login error")
        }
    }

    private fun saveUser() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val fallbackName = user.displayName
            ?: user.email?.substringBefore("@")
            ?: "User"

        val name = pendingName.ifBlank { fallbackName }

        val data = mapOf(
            "uid" to user.uid,
            "name" to name,
            "email" to (user.email ?: ""),
            "updatedAt" to System.currentTimeMillis()
        )

        db.collection("users")
            .document(user.uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {
                pendingName = ""
                loadProfile()
            }
            .addOnFailureListener {
                toast(it.message ?: "Could not save account profile")
                loadProfile()
            }
    }

    private fun loadProfile() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        db.collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener { doc ->
                savedName = doc.getString("name")
                    ?: user.displayName
                    ?: user.email?.substringBefore("@")
                    ?: "User"

                savedProfileId = doc.getString("profileId") ?: ""
                showHome()
            }
            .addOnFailureListener {
                savedName = user.displayName
                    ?: user.email?.substringBefore("@")
                    ?: "User"

                savedProfileId = ""
                showHome()
            }
    }

    private fun showHome() {
        val root = createLayout()

        root.addView(title("STARMaker EVENTS"))
        root.addView(label("Welcome, $savedName"))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        nav.addView(
            navButton("PROFILE") { showProfile() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        nav.addView(
            navButton("EVENTS") { showEvents() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        root.addView(nav)
        root.addView(divider())

        root.addView(title("Choose a section"))
        root.addView(actionButton("MY PROFILE") { showProfile() })
        root.addView(actionButton("AVAILABLE EVENTS") { showEvents() })

        root.addView(actionButton("LOGOUT") {
            auth.signOut()

            googleClient.signOut().addOnCompleteListener {
                savedName = ""
                savedProfileId = ""
                showLogin()
            }
        })

        setContentView(makeScroll(root))
    }

    private fun showProfile() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val root = createLayout()

        root.addView(title("PROFILE NATIVE"))
        root.addView(label("Your profile details are saved to your account."))
        root.addView(label("Account: ${user.email ?: "Signed in"}"))

        val nameField = editText("Your Name")
        nameField.setText(savedName)

        val idField = editText(
            "StarMaker ID Number",
            InputType.TYPE_CLASS_TEXT
        )
        idField.setText(savedProfileId)

        root.addView(label("USER NAME"))
        root.addView(nameField)
        root.addView(label("STARMaker ID NUMBER"))
        root.addView(idField)

        root.addView(actionButton("SAVE / UPDATE PROFILE") {
            val name = nameField.text.toString().trim()
            val profileId = idField.text.toString().trim()

            if (name.isBlank() || profileId.isBlank()) {
                toast("Enter your name and StarMaker ID Number")
                return@actionButton
            }

            if (name.length > 100 || profileId.length > 60) {
                toast("Please check the length of your details")
                return@actionButton
            }

            db.collection("users")
                .document(user.uid)
                .set(
                    mapOf(
                        "uid" to user.uid,
                        "name" to name,
                        "profileId" to profileId,
                        "email" to (user.email ?: ""),
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .addOnSuccessListener {
                    savedName = name
                    savedProfileId = profileId
                    toast("Profile saved successfully")
                    showProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Profile save denied. Check Firestore rules.")
                }
        })

        root.addView(actionButton("GO TO EVENTS") { showEvents() })
        root.addView(actionButton("BACK TO HOME") { showHome() })

        setContentView(makeScroll(root))
    }

    private fun showEvents() {
        val root = createLayout()

        root.addView(title("EVENT NATIVE"))
        root.addView(label("Events published by the owner/admin will appear here."))

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        root.addView(list)
        list.addView(label("Loading published events..."))

        db.collection("events")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->
                list.removeAllViews()

                if (result.isEmpty) {
                    list.addView(label("No published events available right now."))
                } else {
                    for (doc in result.documents) {
                        val eventId = doc.id
                        val eventName = doc.getString("title")
                            ?: doc.getString("eventName")
                            ?: "Event"

                        val details = doc.getString("details") ?: ""

                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(18, 18, 18, 18)
                            setBackgroundColor(pale)
                        }

                        card.addView(title(eventName))

                        if (details.isNotBlank()) {
                            card.addView(label(details))
                        }

                        card.addView(actionButton("REGISTER FOR THIS EVENT") {
                            showRegistration(eventId, eventName)
                        })

                        list.addView(card)
                        list.addView(divider())
                    }
                }
            }
            .addOnFailureListener {
                list.removeAllViews()
                list.addView(label("Unable to load events. Check Firestore event read rules."))
                toast(it.message ?: "Event loading failed")
            }

        root.addView(actionButton("REFRESH EVENTS") { showEvents() })
        root.addView(actionButton("MY PROFILE") { showProfile() })
        root.addView(actionButton("BACK TO HOME") { showHome() })

        setContentView(makeScroll(root))
    }

    private fun showRegistration(
        eventId: String,
        eventName: String
    ) {
        val root = createLayout()

        root.addView(title("EVENT REGISTRATION"))
        root.addView(label("Selected Event: $eventName"))
        root.addView(label("Applicant: $savedName"))
        root.addView(label("Registration number will be generated automatically."))

        val nameField = editText("User Name")
        val profileField = editText("StarMaker ID Number")
        val levelField = editText(
            "ID Level",
            InputType.TYPE_CLASS_NUMBER
        )
        val roomField = editText("Room Number")

        nameField.setText(savedName)
        profileField.setText(savedProfileId)

        root.addView(label("USER NAME"))
        root.addView(nameField)

        root.addView(label("STARMaker ID NUMBER"))
        root.addView(profileField)

        root.addView(label("ID LEVEL"))
        root.addView(levelField)

        root.addView(label("ROOM NUMBER"))
        root.addView(roomField)

        root.addView(label("EVENT NAME"))
        root.addView(readOnlyField(eventName))

        lateinit var submit: Button

        submit = actionButton("SUBMIT REGISTRATION") {
            val user = auth.currentUser

            if (user == null) {
                toast("Please login first")
                showLogin()
                return@actionButton
            }

            val applicantName = nameField.text.toString().trim()
            val profileId = profileField.text.toString().trim()
            val level = levelField.text.toString().trim()
            val room = roomField.text.toString().trim()

            if (
                applicantName.isBlank() ||
                profileId.isBlank() ||
                level.isBlank() ||
                room.isBlank()
            ) {
                toast("Please complete all registration fields")
                return@actionButton
            }

            if (
                applicantName.length > 100 ||
                profileId.length > 60 ||
                level.length > 20 ||
                room.length > 40
            ) {
                toast("Please check the length of your details")
                return@actionButton
            }

            submit.isEnabled = false
            submit.text = "SUBMITTING..."

            val ref = db.collection("registrations").document()
            val registrationNumber =
                "SMER-" + ref.id.take(10).uppercase(Locale.US)

            val submittedAt = System.currentTimeMillis()

            val data = hashMapOf(
                "registrationNumber" to registrationNumber,
                "eventId" to eventId,
                "eventName" to eventName,
                "uid" to user.uid,
                "applicantName" to applicantName,
                "profileId" to profileId,
                "idLevel" to level,
                "roomNumber" to room,
                "submittedAt" to FieldValue.serverTimestamp(),
                "status" to "Submitted"
            )

            ref.set(data)
                .addOnSuccessListener {
                    savedName = applicantName
                    savedProfileId = profileId

                    db.collection("users")
                        .document(user.uid)
                        .set(
                            mapOf(
                                "name" to applicantName,
                                "profileId" to profileId,
                                "updatedAt" to submittedAt
                            ),
                            SetOptions.merge()
                        )

                    showReceipt(
                        registrationNumber,
                        eventName,
                        applicantName,
                        profileId,
                        level,
                        room,
                        submittedAt
                    )
                }
                .addOnFailureListener {
                    submit.isEnabled = true
                    submit.text = "SUBMIT REGISTRATION"
                    toast(it.message ?: "Registration submission failed")
                }
        }

        root.addView(submit)
        root.addView(actionButton("CANCEL / BACK TO EVENTS") {
            showEvents()
        })

        setContentView(makeScroll(root))
    }

    private fun showReceipt(
        number: String,
        event: String,
        applicant: String,
        profile: String,
        level: String,
        room: String,
        time: Long
    ) {
        val root = createLayout()

        root.addView(title("REGISTRATION RECEIPT"))
        root.addView(label("STARMaker EVENT REGISTRATION"))
        root.addView(divider())

        root.addView(label("REGISTRATION NUMBER"))
        root.addView(title(number))

        root.addView(label("USER NAME: $applicant"))
        root.addView(label("STARMaker ID NUMBER: $profile"))
        root.addView(label("ID LEVEL: $level"))
        root.addView(label("ROOM NUMBER: $room"))
        root.addView(label("EVENT NAME: $event"))

        val date = SimpleDateFormat(
            "dd-MM-yyyy hh:mm a",
            Locale.getDefault()
        ).format(Date(time))

        root.addView(label("SUBMITTED: $date"))
        root.addView(label("STATUS: SUBMITTED"))

        root.addView(divider())
        root.addView(label("Please keep your registration number for reference."))

        root.addView(actionButton("BACK TO EVENTS") { showEvents() })
        root.addView(actionButton("BACK TO HOME") { showHome() })

        setContentView(makeScroll(root))
    }

    private fun createLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
            setBackgroundColor(Color.WHITE)

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun makeScroll(view: View): ScrollView {
        return ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.WHITE)
            addView(view)
        }
    }

    private fun title(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 21f
            setTextColor(navy)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }
    }

    private fun label(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 15f
            setTextColor(ink)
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
            setTextColor(ink)
            setPadding(16, 12, 16, 12)

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 10
            }
        }
    }

    private fun readOnlyField(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 16f
            setTextColor(ink)
            setPadding(16, 14, 16, 14)
            setBackgroundColor(pale)
        }
    }

    private fun actionButton(
        textValue: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = textValue
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(blue)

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

    private fun navButton(
        textValue: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = textValue
            isAllCaps = false
            setOnClickListener { action() }
        }
    }

    private fun divider(): View {
        return View(this).apply {
            setBackgroundColor(Color.LTGRAY)

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            ).apply {
                topMargin = 12
                bottomMargin = 12
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
