
package com.starmaker.eventregistration

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
    private lateinit var googleClient:
        com.google.android.gms.auth.api.signin.GoogleSignInClient

    private val googleRequestCode = 7001

    private var pendingName = ""
    private var savedName = ""
    private var savedProfileId = ""
    private var savedPhone = ""
    private var savedBio = ""

    private val purple = Color.rgb(112, 55, 218)
    private val pink = Color.rgb(208, 76, 198)
    private val darkPurple = Color.rgb(70, 25, 120)
    private val ink = Color.rgb(42, 35, 65)
    private val muted = Color.rgb(125, 113, 140)
    private val pale = Color.rgb(249, 240, 255)
    private val white = Color.WHITE

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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

    // ---------------- LOGIN ----------------

    private fun showLogin() {
        val root = createScreen()

        root.addView(space(45))
        root.addView(heading("StarMaker"))
        root.addView(subtitle("EVENT REGISTRATION"))

        val card = createCard()

        val name = input("Full Name")
        val email = input("Email Address")
        email.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS

        val password = input("Password")
        password.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD

        card.addView(fieldLabel("NAME"))
        card.addView(name)
        card.addView(fieldLabel("EMAIL"))
        card.addView(email)
        card.addView(fieldLabel("PASSWORD"))
        card.addView(password)

        card.addView(primaryButton("LOGIN") {
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (e.isBlank() || p.isBlank()) {
                toast("Enter email and password")
                return@primaryButton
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

        card.addView(primaryButton("CREATE ACCOUNT") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (n.isBlank() || e.isBlank() || p.length < 6) {
                toast("Enter name, valid email and password")
                return@primaryButton
            }

            pendingName = n

            auth.createUserWithEmailAndPassword(e, p)
                .addOnSuccessListener { saveUser() }
                .addOnFailureListener {
                    toast(it.message ?: "Account creation failed")
                }
        })

        card.addView(primaryButton("CONTINUE WITH GOOGLE") {
            startActivityForResult(
                googleClient.signInIntent,
                googleRequestCode
            )
        })

        card.addView(primaryButton("FORGOT PASSWORD") {
            val e = email.text.toString().trim()

            if (e.isBlank()) {
                toast("Enter email first")
                return@primaryButton
            }

            auth.sendPasswordResetEmail(e)
                .addOnSuccessListener {
                    toast("Reset email sent")
                }
                .addOnFailureListener {
                    toast(it.message ?: "Unable to send email")
                }
        })

        root.addView(card)
        setContentView(makeScroll(root))
    }

    @Deprecated("Google Sign-In callback")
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
                toast("Google token missing")
                return
            }

            val credential =
                GoogleAuthProvider.getCredential(token, null)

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
        val user = auth.currentUser ?: return

        val name = pendingName.ifBlank {
            user.displayName
                ?: user.email?.substringBefore("@")
                ?: "User"
        }

        db.collection("users")
            .document(user.uid)
            .set(
                mapOf(
                    "uid" to user.uid,
                    "name" to name,
                    "email" to (user.email ?: ""),
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
            .addOnSuccessListener {
                pendingName = ""
                loadProfile()
            }
            .addOnFailureListener {
                toast(it.message ?: "User save failed")
                loadProfile()
            }
    }

    // ---------------- PROFILE DATA ----------------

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
                savedPhone = doc.getString("phone") ?: ""
                savedBio = doc.getString("bio") ?: ""

                showEvents()
            }
            .addOnFailureListener {

                savedName = user.displayName
                    ?: user.email?.substringBefore("@")
                    ?: "User"

                showEvents()
            }
    }

    // ---------------- PROFILE SCREEN ----------------

    private fun showProfile() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val root = createScreen()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            text("‹", 43, white, true),
            LinearLayout.LayoutParams(55, 65)
        )

        header.getChildAt(0).setOnClickListener {
            showEvents()
        }

        header.addView(
            text("Event Native Profile", 25, white, true)
        )

        root.addView(header)

        root.addView(
            text(
                "Complete your profile to register for events",
                15,
                white
            )
        )

        root.addView(space(22))

        val card = createCard()

        val name = input("Enter your full name")
        name.setText(savedName)

        val id = input("e.g., SM12345678")
        id.setText(savedProfileId)

        val phone = input("+92 300 0000000")
        phone.inputType = InputType.TYPE_CLASS_PHONE
        phone.setText(savedPhone)

        val bio = EditText(this).apply {
            hint = "Tell us about yourself...\n(max 150 characters)"
            setText(savedBio)
            textSize = 17f
            setTextColor(ink)
            setHintTextColor(muted)
            gravity = Gravity.TOP
            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(150))
            setPadding(16, 16, 16, 16)
            background = rounded(
                Color.rgb(250, 245, 252),
                18,
                Color.rgb(225, 215, 230)
            )
        }

        card.addView(fieldLabel("Name"))
        card.addView(name)

        card.addView(space(18))
        card.addView(fieldLabel("StarMaker ID"))
        card.addView(id)

        card.addView(space(18))
        card.addView(fieldLabel("Number"))
        card.addView(phone)

        card.addView(space(18))
        card.addView(fieldLabel("Bio"))
        card.addView(bio)

        root.addView(card)
        root.addView(space(18))

        root.addView(primaryButton("Save Profile") {

            val n = name.text.toString().trim()
            val sid = id.text.toString().trim()
            val mobile = phone.text.toString().trim()
            val description = bio.text.toString().trim()

            if (n.isBlank() || sid.isBlank()) {
                toast("Enter your name and StarMaker ID")
                return@primaryButton
            }

            if (n.length > 100 || sid.length > 60) {
                toast("Please check profile details")
                return@primaryButton
            }

            val profileData = hashMapOf<String, Any>(
                "uid" to user.uid,
                "name" to n,
                "profileId" to sid,
                "phone" to mobile,
                "bio" to description,
                "email" to (user.email ?: ""),
                "updatedAt" to System.currentTimeMillis()
            )

            db.collection("users")
                .document(user.uid)
                .set(profileData, SetOptions.merge())
                .addOnSuccessListener {

                    savedName = n
                    savedProfileId = sid
                    savedPhone = mobile
                    savedBio = description

                    toast("Profile saved successfully")
                    showEvents()
                }
                .addOnFailureListener {
                    toast(
                        it.message
                            ?: "Profile save denied. Check Firestore rules."
                    )
                }
        })

        setContentView(makeScroll(root))
    }

    // ---------------- EVENTS SCREEN ----------------

    private fun showEvents() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
            clipToPadding = false
        }

        // Header

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(purple, pink, 28)
            setPadding(
                dp(18),
                dp(22),
                dp(18),
                dp(18)
            )
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = text("Events", 28, white, true)

        titleRow.addView(
            title,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val notification = text("♟", 27, white, true)
        titleRow.addView(notification)

        notification.setOnClickListener {
            toast("You are viewing event notifications")
        }

        val plus = text("＋", 32, white, true)
        plus.setPadding(dp(12), 0, dp(5), 0)
        titleRow.addView(plus)

        plus.setOnClickListener {
            refreshEvents()
        }

        header.addView(titleRow)
        screen.addView(header)

        // Event scroll area

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(pale)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                dp(18),
                dp(20),
                dp(18),
                dp(30)
            )
        }

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(
            eventList,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        scroll.addView(content)

        screen.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        // FIXED BOTTOM NAVIGATION

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(
                dp(15),
                dp(12),
                dp(15),
                dp(12)
            )
            background = rounded(white, dp(35))
            elevation = dp(12).toFloat()
        }

        val profileTab = navTab("◎\nProfile", false)
        val eventTab = navTab("▣\nEvent", true)

        bottom.addView(
            profileTab,
            LinearLayout.LayoutParams(
                0,
                dp(72),
                1f
            ).apply {
                marginEnd = dp(10)
            }
        )

        bottom.addView(
            eventTab,
            LinearLayout.LayoutParams(
                0,
                dp(72),
                1f
            )
        )

        profileTab.setOnClickListener {
            showProfile()
        }

        eventTab.setOnClickListener {
            showEvents()
        }

        // Bottom margin keeps navigation visually separated.

        screen.addView(
            bottom,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(12)
                rightMargin = dp(12)
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        )

        // IMPORTANT: Android system navigation bar safe area.
        // The bottom buttons move above the Android navigation bar.

        ViewCompat.setOnApplyWindowInsetsListener(screen) { view, insets ->

            val navigationInsets = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars()
            )

            view.setPadding(
                0,
                0,
                0,
                navigationInsets.bottom + dp(12)
            )

            insets
        }

        setContentView(screen)
        ViewCompat.requestApplyInsets(screen)

        // Firebase published events

        eventList.addView(
            text("Loading events...", 16, muted)
        )

        db.collection("events")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->

                eventList.removeAllViews()

                if (result.isEmpty) {
                    showEmptyEvents(eventList)
                    return@addOnSuccessListener
                }

                for (doc in result.documents) {

                    val eventId = doc.id

                    val eventName =
                        doc.getString("title")
                            ?: doc.getString("eventName")
                            ?: "StarMaker Event"

                    val details =
                        doc.getString("details") ?: ""

                    val card = createCard()

                    card.addView(
                        text(eventName, 21, darkPurple, true)
                    )

                    if (details.isNotBlank()) {
                        card.addView(
                            text(details, 15, muted)
                        )
                    }

                    val date = doc.getString("date") ?: ""

                    if (date.isNotBlank()) {
                        card.addView(
                            text("Event Date: $date", 14, muted)
                        )
                    }

                    card.addView(primaryButton("Register Now") {
                        if (savedProfileId.isBlank()) {
                            toast("Complete your profile first")
                            showProfile()
                        } else {
                            showRegistration(eventId, eventName)
                        }
                    })

                    eventList.addView(card)
                    eventList.addView(space(12))
                }
            }
            .addOnFailureListener {

                eventList.removeAllViews()

                eventList.addView(
                    text(
                        "Unable to load events.\nPlease check your internet and Firestore rules.",
                        16,
                        muted
                    )
                )

                toast(it.message ?: "Events loading failed")
            }
    }

    private fun showEmptyEvents(parent: LinearLayout) {

        val illustration = TextView(this).apply {
            text = "✦\n\n📅     📋\n\n✧"
            textSize = 43f
            gravity = Gravity.CENTER
            setTextColor(purple)
            setPadding(
                dp(15),
                dp(35),
                dp(15),
                dp(35)
            )
        }

        parent.addView(
            illustration,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(310)
            )
        )

        parent.addView(
            text("No Events Yet", 30, ink, true)
        )

        parent.addView(
            text(
                "Events uploaded from Owner Panel\nwill appear here",
                16,
                muted
            )
        )
    }

    private fun refreshEvents() {
        toast("Refreshing events...")
        showEvents()
    }

    // ---------------- EVENT REGISTRATION ----------------

    private fun showRegistration(
        eventId: String,
        eventName: String
    ) {

        val root = createScreen()

        root.addView(heading("Event Registration"))
        root.addView(subtitle(eventName))

        val card = createCard()

        val name = input("User Name")
        name.setText(savedName)

        val profile = input("StarMaker ID Number")
        profile.setText(savedProfileId)

        val level = input("ID Level")
        level.inputType = InputType.TYPE_CLASS_NUMBER

        val room = input("Room Number")

        card.addView(fieldLabel("USER NAME"))
        card.addView(name)

        card.addView(fieldLabel("STARMaker ID NUMBER"))
        card.addView(profile)

        card.addView(fieldLabel("ID LEVEL"))
        card.addView(level)

        card.addView(fieldLabel("ROOM NUMBER"))
        card.addView(room)

        card.addView(fieldLabel("EVENT NAME"))
        card.addView(readOnly(eventName))

        root.addView(card)

        root.addView(primaryButton("SUBMIT REGISTRATION") {

            val user = auth.currentUser ?: return@primaryButton

            val applicant = name.text.toString().trim()
            val sid = profile.text.toString().trim()
            val idLevel = level.text.toString().trim()
            val roomNumber = room.text.toString().trim()

            if (
                applicant.isBlank() ||
                sid.isBlank() ||
                idLevel.isBlank() ||
                roomNumber.isBlank()
            ) {
                toast("Complete all registration details")
                return@primaryButton
            }

            val ref = db.collection("registrations").document()

            val registrationNumber =
                "SMER-" + ref.id.take(10).uppercase(Locale.US)

            val submittedAt = System.currentTimeMillis()

            val data = hashMapOf(
                "registrationNumber" to registrationNumber,
                "eventId" to eventId,
                "eventName" to eventName,
                "uid" to user.uid,
                "applicantName" to applicant,
                "profileId" to sid,
                "idLevel" to idLevel,
                "roomNumber" to roomNumber,
                "submittedAt" to FieldValue.serverTimestamp(),
                "status" to "Submitted"
            )

            ref.set(data)
                .addOnSuccessListener {

                    savedName = applicant
                    savedProfileId = sid

                    showReceipt(
                        registrationNumber,
                        eventName,
                        applicant,
                        sid,
                        idLevel,
                        roomNumber,
                        submittedAt
                    )
                }
                .addOnFailureListener {
                    toast(
                        it.message ?: "Registration submission failed"
                    )
                }
        })

        root.addView(secondaryButton("BACK TO EVENTS") {
            showEvents()
        })

        setContentView(makeScroll(root))
    }

    // ---------------- RECEIPT ----------------

    private fun showReceipt(
        number: String,
        event: String,
        applicant: String,
        profile: String,
        level: String,
        room: String,
        time: Long
    ) {

        val root = createScreen()

        root.addView(heading("Registration Receipt"))

        val card = createCard()

        card.addView(
            text("SUCCESSFULLY REGISTERED", 19, purple, true)
        )

        card.addView(space(15))

        card.addView(
            text("REGISTRATION NUMBER", 13, muted, true)
        )

        card.addView(
            text(number, 25, darkPurple, true)
        )

        card.addView(divider())

        card.addView(text("User Name: $applicant", 16, ink))
        card.addView(text("StarMaker ID: $profile", 16, ink))
        card.addView(text("ID Level: $level", 16, ink))
        card.addView(text("Room Number: $room", 16, ink))
        card.addView(text("Event Name: $event", 16, ink))

        val date = SimpleDateFormat(
            "dd-MM-yyyy hh:mm a",
            Locale.getDefault()
        ).format(Date(time))

        card.addView(text("Submitted: $date", 14, muted))
        card.addView(text("Status: SUBMITTED", 16, purple, true))

        root.addView(card)

        root.addView(primaryButton("BACK TO EVENTS") {
            showEvents()
        })

        setContentView(makeScroll(root))
    }

    // ---------------- UI COMPONENTS ----------------

    private fun createScreen(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                dp(22),
                dp(25),
                dp(22),
                dp(25)
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.rgb(155, 93, 230),
                    Color.rgb(204, 115, 222),
                    Color.rgb(245, 188, 239)
                )
            )
        }
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(20),
                dp(22),
                dp(20),
                dp(22)
            )
            background = rounded(
                white,
                dp(27),
                Color.rgb(238, 225, 244)
            )
            elevation = dp(7).toFloat()

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        }
    }

    private fun heading(value: String): TextView {
        return text(value, 27, white, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
        }
    }

    private fun subtitle(value: String): TextView {
        return text(value, 15, white).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(15))
        }
    }

    private fun fieldLabel(value: String): TextView {
        return text(value, 17, darkPurple, true).apply {
            setPadding(dp(5), dp(8), 0, dp(5))
        }
    }

    private fun text(
        value: String,
        size: Int,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
    }

    private fun input(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            textSize = 17f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine(true)
            setPadding(
                dp(17),
                dp(12),
                dp(17),
                dp(12)
            )
            background = rounded(
                Color.rgb(250, 246, 252),
                dp(17),
                Color.rgb(222, 211, 228)
            )

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(59)
            )
        }
    }

    private fun readOnly(value: String): TextView {
        return text(value, 16, ink).apply {
            background = rounded(pale, dp(15))
            setPadding(
                dp(15),
                dp(15),
                dp(15),
                dp(15)
            )
        }
    }

    private fun primaryButton(
        value: String,
        action: () -> Unit
    ): Button {

        return Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 17f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            background = gradient(purple, pink, dp(18))
            elevation = dp(5).toFloat()

            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(57)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            }
        }
    }

    private fun secondaryButton(
        value: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = value
            isAllCaps = false
            setTextColor(darkPurple)
            setOnClickListener { action() }
        }
    }

    // ---------------- BOTTOM NAVIGATION TAB ----------------

    private fun navTab(
        value: String,
        selected: Boolean
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = 18f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD

            minimumHeight = dp(72)
            isClickable = true
            isFocusable = true

            setPadding(
                dp(8),
                dp(8),
                dp(8),
                dp(8)
            )

            setTextColor(if (selected) white else ink)

            background = if (selected) {
                gradient(purple, pink, dp(17))
            } else {
                rounded(Color.rgb(222, 218, 230), dp(17))
            }
        }
    }

    private fun rounded(
        color: Int,
        radius: Int,
        stroke: Int = Color.TRANSPARENT
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()

            if (stroke != Color.TRANSPARENT) {
                setStroke(dp(1), stroke)
            }
        }
    }

    private fun gradient(
        start: Int,
        end: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(start, end)
        ).apply {
            cornerRadius = radius.toFloat()
        }
    }

    private fun divider(): View {
        return View(this).apply {
            setBackgroundColor(Color.LTGRAY)

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        }
    }

    private fun space(height: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                1,
                dp(height)
            )
        }
    }

    private fun makeScroll(view: View): ScrollView {
        return ScrollView(this).apply {
            isFillViewport = true
            addView(view)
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
