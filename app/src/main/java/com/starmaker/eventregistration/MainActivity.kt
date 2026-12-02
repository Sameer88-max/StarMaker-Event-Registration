
package com.starmaker.eventregistration

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient:
        com.google.android.gms.auth.api.signin.GoogleSignInClient

    private val googleRequestCode = 7001
    private val mainHandler = Handler(Looper.getMainLooper())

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

    private val defaultFields = listOf(
        "applicantName",
        "profileId",
        "idLevel",
        "roomNumber"
    )

    private data class CustomField(
        val key: String,
        val label: String,
        val type: String,
        val required: Boolean,
        val options: List<String>
    )

    private data class FormControl(
        val field: CustomField,
        val editText: EditText? = null,
        val spinner: Spinner? = null
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        val options = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(
                getString(R.string.default_web_client_id)
            )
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
                toast("Enter name, email and minimum 6 character password")
                return@primaryButton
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

    // ---------------- PROFILE ----------------

    private fun loadProfile() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        db.collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener { document ->

                savedName = document.getString("name")
                    ?: user.displayName
                    ?: user.email?.substringBefore("@")
                    ?: "User"

                savedProfileId =
                    document.getString("profileId") ?: ""

                savedPhone =
                    document.getString("phone") ?: ""

                savedBio =
                    document.getString("bio") ?: ""

                showEvents()
            }
            .addOnFailureListener {
                savedName = user.displayName
                    ?: user.email?.substringBefore("@")
                    ?: "User"

                showEvents()
            }
    }

    private fun showProfile() {
        val user = auth.currentUser ?: run {
            showLogin()
            return
        }

        val root = createScreen()

        root.addView(heading("My Profile"))

        val card = createCard()

        val name = input("Enter your full name")
        name.setText(savedName)

        val id = input("Enter StarMaker ID Number")
        id.setText(savedProfileId)

        val phone = input("Enter phone number")
        phone.inputType = InputType.TYPE_CLASS_PHONE
        phone.setText(savedPhone)

        val bio = EditText(this).apply {
            hint = "Tell us about yourself"
            setText(savedBio)
            textSize = 17f
            setTextColor(ink)
            minLines = 3
            maxLines = 4
            gravity = Gravity.TOP
            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(150))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(
                Color.rgb(250, 245, 252),
                dp(18),
                Color.rgb(225, 215, 230)
            )
        }

        card.addView(fieldLabel("NAME"))
        card.addView(name)
        card.addView(space(12))
        card.addView(fieldLabel("STAMAKER ID"))
        card.addView(id)
        card.addView(space(12))
        card.addView(fieldLabel("PHONE NUMBER"))
        card.addView(phone)
        card.addView(space(12))
        card.addView(fieldLabel("BIO"))
        card.addView(bio)

        root.addView(card)

        root.addView(primaryButton("SAVE PROFILE") {

            val n = name.text.toString().trim()
            val sid = id.text.toString().trim()
            val mobile = phone.text.toString().trim()
            val description = bio.text.toString().trim()

            if (n.isBlank() || sid.isBlank()) {
                toast("Enter name and StarMaker ID")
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
                    toast(it.message ?: "Profile save failed")
                }
        })

        root.addView(secondaryButton("BACK TO EVENTS") {
            showEvents()
        })

        setContentView(makeScroll(root))
    }

    // ---------------- IMAGE LOADER ----------------

    private fun loadPoster(
        imageView: ImageView,
        imageUrl: String
    ) {
        if (imageUrl.isBlank()) return

        imageView.tag = imageUrl

        Thread {
            var connection: HttpURLConnection? = null

            try {
                connection = URL(imageUrl)
                    .openConnection() as HttpURLConnection

                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.instanceFollowRedirects = true
                connection.requestMethod = "GET"
                connection.connect()

                if (connection.responseCode == 200) {
                    val bitmap = connection.inputStream.use {
                        BitmapFactory.decodeStream(it)
                    }

                    if (bitmap != null) {
                        mainHandler.post {
                            if (imageView.tag == imageUrl) {
                                imageView.setImageBitmap(bitmap)
                                imageView.visibility = View.VISIBLE
                            }
                        }
                    }
                }

            } catch (e: Exception) {
                mainHandler.post {
                    if (imageView.tag == imageUrl) {
                        imageView.setImageResource(
                            android.R.drawable.ic_menu_gallery
                        )
                    }
                }
            } finally {
                connection?.disconnect()
            }

        }.start()
    }

    // ---------------- EVENTS SCREEN ----------------

    private fun showEvents() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(purple, pink, dp(28))
            setPadding(dp(18), dp(22), dp(18), dp(18))
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleRow.addView(
            text("StarMaker Events", 26, white, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val refresh = text("↻", 30, white, true)
        titleRow.addView(refresh)
        refresh.setOnClickListener {
            showEvents()
        }

        header.addView(titleRow)
        header.addView(
            text("Official Event Registration", 14, white)
        )

        screen.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(30))
        }

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(eventList)
        scroll.addView(content)

        screen.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = rounded(white, dp(35))
            elevation = dp(12).toFloat()
        }

        val profileTab = navTab("◎\nProfile", false)
        val eventTab = navTab("▣\nEvents", true)

        bottom.addView(
            profileTab,
            LinearLayout.LayoutParams(0, dp(72), 1f)
        )

        bottom.addView(
            eventTab,
            LinearLayout.LayoutParams(0, dp(72), 1f)
        )

        profileTab.setOnClickListener {
            showProfile()
        }

        eventTab.setOnClickListener {
            showEvents()
        }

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

        ViewCompat.setOnApplyWindowInsetsListener(screen) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars()
            )

            view.setPadding(0, 0, 0, bars.bottom + dp(12))
            insets
        }

        setContentView(screen)
        ViewCompat.requestApplyInsets(screen)

        eventList.addView(
            text("Loading published events...", 16, muted)
        )

        db.collection("events")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->

                eventList.removeAllViews()

                if (result.isEmpty) {
                    eventList.addView(
                        text(
                            "No Events Yet\nEvents published from Owner Panel will appear here.",
                            19,
                            darkPurple,
                            true
                        )
                    )
                    return@addOnSuccessListener
                }

                val documents = result.documents.sortedByDescending {
                    "${it.getString("date") ?: ""} ${it.getString("time") ?: ""}"
                }

                for (document in documents) {

                    val eventId = document.id

                    val eventName =
                        document.getString("title")
                            ?: document.getString("eventName")
                            ?: "StarMaker Event"

                    val date =
                        document.getString("date") ?: ""

                    val time =
                        document.getString("time") ?: ""

                    val venue =
                        document.getString("venue") ?: ""

                    val host =
                        document.getString("host") ?: ""

                    val posterURL =
                        document.getString("posterURL")
                            ?: document.getString("posterUrl")
                            ?: ""

                    val details =
                        document.getString("details") ?: ""

                    val card = createCard()

                    // EVENT POSTER
                    if (posterURL.isNotBlank()) {

                        val poster = ImageView(this).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(280)
                            ).apply {
                                bottomMargin = dp(14)
                            }

                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setBackgroundColor(
                                Color.rgb(242, 238, 248)
                            )
                            visibility = View.VISIBLE
                        }

                        card.addView(poster)
                        loadPoster(poster, posterURL)
                    }

                    // EVENT TITLE
                    card.addView(
                        text(eventName, 22, darkPurple, true)
                    )

                    if (details.isNotBlank()) {
                        card.addView(
                            text(details, 15, muted)
                        )
                    }

                    card.addView(divider())

                    // DATE
                    if (date.isNotBlank()) {
                        card.addView(
                            text("📅 Event Date: $date", 15, ink)
                        )
                    }

                    // TIME
                    if (time.isNotBlank()) {
                        card.addView(
                            text("🕒 Event Time: $time", 15, ink)
                        )
                    }

                    // VENUE
                    if (venue.isNotBlank()) {
                        card.addView(
                            text("📍 Venue / Room ID: $venue", 15, ink)
                        )
                    }

                    // HOST
                    if (host.isNotBlank()) {
                        card.addView(
                            text("🎤 Host: $host", 15, ink)
                        )
                    }

                    card.addView(space(10))

                    card.addView(primaryButton("REGISTER NOW") {

                        if (savedProfileId.isBlank()) {
                            toast("Complete your profile first")
                            showProfile()
                        } else {
                            loadEventRegistration(eventId)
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
                        "Unable to load events. Check internet and Firestore rules.",
                        16,
                        muted
                    )
                )

                toast(it.message ?: "Events loading failed")
            }
    }

    // ---------------- EVENT REGISTRATION ----------------

    private fun loadEventRegistration(eventId: String) {

        db.collection("events")
            .document(eventId)
            .get()
            .addOnSuccessListener { document ->

                if (!document.exists() ||
                    document.getBoolean("published") != true
                ) {
                    toast("This event is no longer available")
                    showEvents()
                    return@addOnSuccessListener
                }

                val eventName =
                    document.getString("title")
                        ?: document.getString("eventName")
                        ?: "StarMaker Event"

                val selectedFields =
                    (document.get("registrationFields") as? List<*>)
                        ?.mapNotNull { it as? String }
                        ?: defaultFields

                val customFields =
                    readCustomFields(document.get("customFields"))

                showRegistration(
                    eventId,
                    eventName,
                    selectedFields,
                    customFields
                )
            }
            .addOnFailureListener {
                toast(it.message ?: "Unable to load registration form")
            }
    }

    private fun readCustomFields(raw: Any?): List<CustomField> {

        val list = raw as? List<*> ?: return emptyList()

        return list.mapNotNull { item ->

            val map = item as? Map<*, *>
                ?: return@mapNotNull null

            val key = map["key"] as? String
                ?: return@mapNotNull null

            val label = map["label"] as? String
                ?: return@mapNotNull null

            val type = map["type"] as? String ?: "text"
            val required = map["required"] as? Boolean ?: true

            val options = (map["options"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?: emptyList()

            if (key.isBlank() || label.isBlank()) {
                return@mapNotNull null
            }

            if (type !in listOf(
                    "text",
                    "number",
                    "date",
                    "dropdown"
                )
            ) {
                return@mapNotNull null
            }

            CustomField(
                key,
                label,
                type,
                required,
                options
            )

        }.take(20)
    }

    // ---------------- REGISTRATION FORM ----------------

    private fun showRegistration(
        eventId: String,
        eventName: String,
        standardFields: List<String>,
        customFields: List<CustomField>
    ) {

        val root = createScreen()

        root.addView(heading("Event Registration"))
        root.addView(subtitle(eventName))

        val card = createCard()

        val standardControls = mutableMapOf<String, EditText>()
        val customControls = mutableListOf<FormControl>()

        fun addStandard(
            key: String,
            label: String,
            initialValue: String = "",
            number: Boolean = false
        ) {

            card.addView(fieldLabel(label))

            val edit = input("Enter $label")
            edit.setText(initialValue)

            if (number) {
                edit.inputType = InputType.TYPE_CLASS_NUMBER
            }

            standardControls[key] = edit
            card.addView(edit)
        }

        if ("applicantName" in standardFields) {
            addStandard(
                "applicantName",
                "USER NAME",
                savedName
            )
        }

        if ("profileId" in standardFields) {
            addStandard(
                "profileId",
                "STAMAKER ID NUMBER",
                savedProfileId
            )
        }

        if ("idLevel" in standardFields) {
            addStandard(
                "idLevel",
                "ID LEVEL",
                number = true
            )
        }

        if ("roomNumber" in standardFields) {
            addStandard(
                "roomNumber",
                "ROOM NUMBER"
            )
        }

        if ("eventName" in standardFields) {
            card.addView(fieldLabel("EVENT NAME"))
            card.addView(readOnly(eventName))
        }

        if (customFields.isNotEmpty()) {

            card.addView(space(15))

            card.addView(
                text("Additional Questions", 21, darkPurple, true)
            )

            customFields.forEach { field ->

                card.addView(space(10))

                card.addView(
                    fieldLabel(
                        field.label +
                            if (field.required) " *" else " (Optional)"
                    )
                )

                when (field.type) {

                    "dropdown" -> {

                        val choices = listOf("Select an option") +
                            field.options

                        val spinner = Spinner(this)

                        val adapter = ArrayAdapter(
                            this,
                            android.R.layout.simple_spinner_item,
                            choices
                        )

                        adapter.setDropDownViewResource(
                            android.R.layout.simple_spinner_dropdown_item
                        )

                        spinner.adapter = adapter

                        card.addView(
                            spinner,
                            LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(55)
                            )
                        )

                        customControls.add(
                            FormControl(field, spinner = spinner)
                        )
                    }

                    "date" -> {

                        val dateInput = input("Select date")

                        dateInput.isFocusable = false
                        dateInput.isClickable = true

                        dateInput.setOnClickListener {

                            val calendar = Calendar.getInstance()

                            DatePickerDialog(
                                this,
                                { _, year, month, day ->

                                    dateInput.setText(
                                        String.format(
                                            Locale.US,
                                            "%04d-%02d-%02d",
                                            year,
                                            month + 1,
                                            day
                                        )
                                    )
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }

                        card.addView(dateInput)

                        customControls.add(
                            FormControl(field, editText = dateInput)
                        )
                    }

                    else -> {

                        val edit = input("Enter ${field.label}")

                        if (field.type == "number") {
                            edit.inputType =
                                InputType.TYPE_CLASS_NUMBER or
                                InputType.TYPE_NUMBER_FLAG_DECIMAL
                        }

                        card.addView(edit)

                        customControls.add(
                            FormControl(field, editText = edit)
                        )
                    }
                }
            }
        }

        if (standardFields.isEmpty() && customFields.isEmpty()) {
            card.addView(
                text(
                    "No registration questions configured for this event.",
                    16,
                    muted
                )
            )
        }

        root.addView(card)

        root.addView(primaryButton("SUBMIT REGISTRATION") {

            val user = auth.currentUser ?: run {
                showLogin()
                return@primaryButton
            }

            val standardAnswers = mutableMapOf<String, String>()

            for ((key, edit) in standardControls) {

                val value = edit.text.toString().trim()

                if (value.isBlank()) {
                    toast("Please complete all required details")
                    edit.requestFocus()
                    return@primaryButton
                }

                standardAnswers[key] = value
            }

            val applicant =
                standardAnswers["applicantName"] ?: savedName

            val profile =
                standardAnswers["profileId"] ?: savedProfileId

            if (applicant.isBlank() || profile.isBlank()) {
                toast("User Name and StarMaker ID are required")
                return@primaryButton
            }

            val customAnswers = mutableMapOf<String, Any>()

            for (control in customControls) {

                val field = control.field

                val value = if (control.spinner != null) {

                    val selected = control.spinner.selectedItem
                        ?.toString() ?: ""

                    if (selected == "Select an option") "" else selected

                } else {
                    control.editText?.text?.toString()?.trim() ?: ""
                }

                if (field.required && value.isBlank()) {
                    toast("Please answer: ${field.label}")
                    control.editText?.requestFocus()
                    return@primaryButton
                }

                if (value.isNotBlank()) {
                    customAnswers[field.key] = value
                }
            }

            val registrationRef =
                db.collection("registrations").document()

            val registrationNumber =
                "SMER-" +
                    registrationRef.id
                        .take(10)
                        .uppercase(Locale.US)

            val registrationData = hashMapOf<String, Any>(
                "registrationNumber" to registrationNumber,
                "eventId" to eventId,
                "eventName" to eventName,
                "uid" to user.uid,
                "applicantName" to applicant,
                "profileId" to profile,
                "customAnswers" to customAnswers,
                "submittedAt" to FieldValue.serverTimestamp(),
                "status" to "Submitted"
            )

            standardAnswers["idLevel"]?.let {
                registrationData["idLevel"] = it
            }

            standardAnswers["roomNumber"]?.let {
                registrationData["roomNumber"] = it
            }

            registrationRef.set(registrationData)
                .addOnSuccessListener {

                    savedName = applicant
                    savedProfileId = profile

                    showReceipt(
                        registrationNumber,
                        eventName,
                        applicant,
                        profile,
                        standardAnswers["idLevel"] ?: "",
                        standardAnswers["roomNumber"] ?: "",
                        customAnswers
                    )
                }
                .addOnFailureListener {
                    toast(
                        it.message
                            ?: "Registration submission failed. Check Firestore rules."
                    )
                }
        })

        root.addView(secondaryButton("BACK TO EVENTS") {
            showEvents()
        })

        setContentView(makeScroll(root))
    }

    // ---------------- REGISTRATION RECEIPT ----------------

    private fun showReceipt(
        number: String,
        event: String,
        applicant: String,
        profile: String,
        level: String,
        room: String,
        customAnswers: Map<String, Any>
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

        if (level.isNotBlank()) {
            card.addView(text("ID Level: $level", 16, ink))
        }

        if (room.isNotBlank()) {
            card.addView(text("Room Number: $room", 16, ink))
        }

        card.addView(text("Event Name: $event", 16, ink))

        if (customAnswers.isNotEmpty()) {

            card.addView(divider())

            card.addView(
                text("Additional Answers", 18, darkPurple, true)
            )

            customAnswers.forEach { (key, value) ->
                card.addView(
                    text("$key: $value", 15, ink)
                )
            }
        }

        card.addView(
            text("Status: SUBMITTED", 16, purple, true)
        )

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

        return text(value, 16, darkPurple, true).apply {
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

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }

            gravity = Gravity.CENTER_VERTICAL

            setPadding(
                dp(4),
                dp(6),
                dp(4),
                dp(6)
            )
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
            setPadding(dp(15), dp(15), dp(15), dp(15))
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

            setOnClickListener {
                action()
            }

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

            setOnClickListener {
                action()
            }
        }
    }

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
