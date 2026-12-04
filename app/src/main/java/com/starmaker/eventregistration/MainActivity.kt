
package com.starmaker.eventregistration

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient: com.google.android.gms.auth.api.signin.GoogleSignInClient

    private var eventsListener: ListenerRegistration? = null
    private var pendingName = ""
    private var savedName = "User"
    private var savedPhone = ""
    private var savedBio = ""
    private var savedGender = "Prefer Not to Say"
    private var accountData = hashMapOf<String, Any>()

    private val googleRequestCode = 7001

    private val purple = Color.rgb(112, 55, 218)
    private val pink = Color.rgb(208, 76, 198)
    private val darkPurple = Color.rgb(70, 25, 120)
    private val ink = Color.rgb(42, 35, 65)
    private val muted = Color.rgb(125, 113, 140)
    private val pale = Color.rgb(249, 240, 255)
    private val white = Color.WHITE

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

    override fun onDestroy() {
        stopListener()
        super.onDestroy()
    }

    private fun stopListener() {
        eventsListener?.remove()
        eventsListener = null
    }

    private fun userId(): String =
        auth.currentUser?.uid ?: ""

    private fun userRef() =
        db.collection("users").document(userId())

    // ---------------- LOGIN ----------------

    private fun showLogin() {
        stopListener()

        val root = screen()
        root.addView(space(35))
        root.addView(heading("StarMaker"))
        root.addView(subtitle("OFFICIAL ACCOUNT"))

        val card = card()
        val name = input("Full Name")
        val email = input("Email Address")
        email.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS

        val password = input("Password")
        password.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD

        card.addView(label("NAME"))
        card.addView(name)
        card.addView(label("EMAIL"))
        card.addView(email)
        card.addView(label("PASSWORD"))
        card.addView(password)

        card.addView(button("LOGIN") {
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (e.isBlank() || p.isBlank()) {
                toast("Enter email and password")
                return@button
            }

            auth.signInWithEmailAndPassword(e, p)
                .addOnSuccessListener {
                    loadProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Login failed")
                }
        })

        card.addView(button("CREATE ACCOUNT") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (n.isBlank() || e.isBlank() || p.length < 6) {
                toast("Enter name, email and minimum 6 character password")
                return@button
            }

            pendingName = n

            auth.createUserWithEmailAndPassword(e, p)
                .addOnSuccessListener {
                    createUser()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Account creation failed")
                }
        })

        card.addView(button("CONTINUE WITH GOOGLE") {
            startActivityForResult(
                googleClient.signInIntent,
                googleRequestCode
            )
        })

        card.addView(button("FORGOT PASSWORD") {
            val e = email.text.toString().trim()

            if (e.isBlank()) {
                toast("Enter email first")
                return@button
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
        setContentView(scroll(root))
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
                    createUser()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Google login failed")
                }

        } catch (e: Exception) {
            toast(e.message ?: "Google login error")
        }
    }

    private fun createUser() {
        val user = auth.currentUser ?: return

        val name = pendingName.ifBlank {
            user.displayName
                ?: user.email?.substringBefore("@")
                ?: "User"
        }

        val data = hashMapOf<String, Any>(
            "uid" to user.uid,
            "name" to name,
            "email" to (user.email ?: ""),
            "gender" to "Prefer Not to Say",
            "createdAt" to FieldValue.serverTimestamp()
        )

        userRef().set(data, SetOptions.merge())
            .addOnSuccessListener {
                pendingName = ""
                loadProfile()
            }
            .addOnFailureListener {
                toast(it.message ?: "Account save failed")
            }
    }

    // ---------------- LOAD PROFILE ----------------

    private fun loadProfile() {
        if (auth.currentUser == null) {
            showLogin()
            return
        }

        userRef().get()
            .addOnSuccessListener { doc ->

                savedName = doc.getString("name")
                    ?: auth.currentUser?.displayName
                    ?: "User"

                savedPhone = doc.getString("phone") ?: ""
                savedBio = doc.getString("bio") ?: ""
                savedGender = doc.getString("gender")
                    ?: "Prefer Not to Say"

                accountData.clear()
                accountData.putAll(doc.data ?: emptyMap())

                showEvents()
            }
            .addOnFailureListener {
                toast(it.message ?: "Profile loading failed")
                showEvents()
            }
    }

    // ---------------- EVENTS ----------------

    private fun showEvents() {
        stopListener()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(purple, pink)
            setPadding(dp(18), dp(22), dp(18), dp(18))
        }

        header.addView(text("StarMaker Events", 25, white, true))
        header.addView(text("Official Event Registration", 14, white))
        root.addView(header)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(20))
        }

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(eventList)

        val scroller = ScrollView(this)
        scroller.addView(content)

        root.addView(
            scroller,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        root.addView(bottomNavigation("Events"))
        setContentView(root)

        eventList.addView(text("Loading events...", 16, muted))

        eventsListener = db.collection("events")
            .whereEqualTo("published", true)
            .addSnapshotListener { result, error ->

                if (isFinishing || isDestroyed) return@addSnapshotListener

                eventList.removeAllViews()

                if (error != null) {
                    eventList.addView(
                        text("Unable to load events: ${error.localizedMessage}", 15, muted)
                    )
                    return@addSnapshotListener
                }

                if (result == null || result.isEmpty) {
                    eventList.addView(
                        text("No Events Yet", 20, darkPurple, true)
                    )
                    return@addSnapshotListener
                }

                result.documents.forEach { doc ->

                    val eventId = doc.id
                    val title = doc.getString("title")
                        ?: doc.getString("eventName")
                        ?: "StarMaker Event"

                    val date = doc.getString("date") ?: ""
                    val time = doc.getString("time") ?: ""
                    val venue = doc.getString("venue") ?: ""
                    val host = doc.getString("host") ?: ""
                    val details = doc.getString("details") ?: ""

                    val eventCard = card()
                    eventCard.addView(text(title, 21, darkPurple, true))

                    if (details.isNotBlank()) {
                        eventCard.addView(text(details, 15, muted))
                    }

                    if (date.isNotBlank()) {
                        eventCard.addView(text("Date: $date", 15, ink))
                    }

                    if (time.isNotBlank()) {
                        eventCard.addView(text("Time: $time", 15, ink))
                    }

                    if (venue.isNotBlank()) {
                        eventCard.addView(text("Venue: $venue", 15, ink))
                    }

                    if (host.isNotBlank()) {
                        eventCard.addView(text("Host: $host", 15, ink))
                    }

                    eventCard.addView(button("REGISTER NOW") {
                        submitEventRegistration(eventId, title)
                    })

                    eventList.addView(eventCard)
                }
            }
    }

    private fun submitEventRegistration(
        eventId: String,
        eventName: String
    ) {
        val user = auth.currentUser ?: return

        val card = card()
        val name = input("Applicant Name")
        name.setText(savedName)

        val profileId = input("StarMaker ID Number")
        val level = input("ID Level")
        level.inputType = InputType.TYPE_CLASS_NUMBER

        val room = input("Room Number")

        card.addView(label("USER NAME"))
        card.addView(name)
        card.addView(label("STAMAKER ID"))
        card.addView(profileId)
        card.addView(label("ID LEVEL"))
        card.addView(level)
        card.addView(label("ROOM NUMBER"))
        card.addView(room)

        val root = screen()
        root.addView(heading("Event Registration"))
        root.addView(subtitle(eventName))
        root.addView(card)

        root.addView(button("SUBMIT REGISTRATION") {

            val n = name.text.toString().trim()
            val sid = profileId.text.toString().trim()

            if (n.isBlank() || sid.isBlank()) {
                toast("Enter name and StarMaker ID")
                return@button
            }

            val ref = db.collection("registrations").document()

            val registrationNumber =
                "SMER-" + ref.id.take(10).uppercase(Locale.US)

            val data = hashMapOf<String, Any>(
                "registrationNumber" to registrationNumber,
                "eventId" to eventId,
                "eventName" to eventName,
                "uid" to user.uid,
                "applicantName" to n,
                "profileId" to sid,
                "idLevel" to level.text.toString().trim(),
                "roomNumber" to room.text.toString().trim(),
                "submittedAt" to FieldValue.serverTimestamp(),
                "status" to "Submitted"
            )

            ref.set(data)
                .addOnSuccessListener {
                    toast("Registration submitted: $registrationNumber")
                    showEvents()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Registration failed")
                }
        })

        root.addView(secondary("BACK TO EVENTS") {
            showEvents()
        })

        setContentView(scroll(root))
    }

    // ---------------- PROFILE MENU ----------------

    private fun showProfile() {
        stopListener()

        val root = screen()
        root.addView(heading("My Profile"))
        root.addView(subtitle("ACCOUNT CENTER"))

        val user = auth.currentUser ?: return

        val profileCard = card()

        profileCard.addView(
            text(savedName, 23, darkPurple, true)
        )

        profileCard.addView(
            text("Permanent Account ID", 13, muted, true)
        )

        profileCard.addView(
            text(user.uid, 13, ink)
        )

        profileCard.addView(
            text("Email: ${user.email ?: ""}", 14, ink)
        )

        root.addView(profileCard)

        val menu = listOf(
            "👤  Name",
            "🆔  ID Number",
            "⭐  ID Level",
            "👑  VIP",
            "➡️  Following",
            "👥  Followers",
            "⚧️  Gender",
            "🛍️  Store",
            "👛  Wallet",
            "🪙  Coins",
            "💎  Black Diamonds",
            "💸  Withdrawal",
            "💚  Easypaisa",
            "❤️  JazzCash",
            "🏦  Accounts",
            "✅  Submit",
            "🏢  Department",
            "🎖️  BSD"
        )

        menu.forEach { item ->
            root.addView(button(item) {
                openSection(item.substringAfter("  ").trim())
            })
        }

        root.addView(button("LOG OUT") {
            stopListener()
            auth.signOut()
            googleClient.signOut()
            showLogin()
        })

        root.addView(bottomNavigation("Profile"))
        setContentView(scroll(root))
    }

    // ---------------- ACCOUNT SECTIONS ----------------

    private fun openSection(section: String) {
        stopListener()

        when (section) {
            "Name" -> nameScreen()
            "ID Number" -> informationScreen(
                "ID Number",
                "Your permanent account ID is your Firebase account UID:\n${userId()}"
            )
            "ID Level" -> loadAccountInformation(
                "ID Level",
                "idLevel",
                "exp",
                "ID Level information"
            )
            "VIP" -> loadAccountInformation(
                "VIP",
                "vipStatus",
                "vipExpiry",
                "VIP information"
            )
            "Following" -> listScreen("following")
            "Followers" -> listScreen("followers")
            "Gender" -> genderScreen()
            "Store" -> storeScreen()
            "Wallet" -> walletScreen()
            "Coins" -> loadAccountInformation(
                "Coins",
                "coins",
                "coinBalance",
                "Coin balance"
            )
            "Black Diamonds" -> loadAccountInformation(
                "Black Diamonds",
                "blackDiamonds",
                "diamondBalance",
                "Diamond balance"
            )
            "Withdrawal" -> withdrawalScreen()
            "Easypaisa" -> paymentScreen("Easypaisa")
            "JazzCash" -> paymentScreen("JazzCash")
            "Accounts" -> paymentScreen("Bank")
            "Submit" -> submitScreen()
            "Department" -> applicationScreen("Department")
            "BSD" -> applicationScreen("BSD")
            else -> informationScreen(section, "Section unavailable")
        }
    }

    // ---------------- NAME ----------------

    private fun nameScreen() {
        val root = screen()
        root.addView(heading("Name"))

        val card = card()
        val name = input("Enter your name")
        name.setText(savedName)

        card.addView(label("DISPLAY NAME"))
        card.addView(name)
        root.addView(card)

        root.addView(button("SAVE NAME") {
            val value = name.text.toString().trim()

            if (value.isBlank() || value.length > 100) {
                toast("Enter a valid name")
                return@button
            }

            userRef().update(
                mapOf(
                    "name" to value,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener {
                savedName = value
                toast("Name updated")
                showProfile()
            }.addOnFailureListener {
                toast(it.message ?: "Name update failed")
            }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- GENDER ----------------

    private fun genderScreen() {
        val root = screen()
        root.addView(heading("Gender"))

        val card = card()
        val choices = listOf(
            "Male",
            "Female",
            "Other",
            "Prefer Not to Say"
        )

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            choices
        )

        val selected = choices.indexOf(savedGender)
        if (selected >= 0) spinner.setSelection(selected)

        card.addView(label("SELECT GENDER"))
        card.addView(spinner)
        root.addView(card)

        root.addView(button("SAVE") {
            val value = spinner.selectedItem.toString()

            userRef().update("gender", value)
                .addOnSuccessListener {
                    savedGender = value
                    toast("Gender updated")
                    showProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Update failed")
                }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- STORE ----------------

    private fun storeScreen() {
        val root = screen()
        root.addView(heading("Store"))

        root.addView(text("PROFILE FRAMES", 19, darkPurple, true))
        loadStoreItems(root, "frames")

        root.addView(space(15))
        root.addView(text("ROOM BACKGROUNDS", 19, darkPurple, true))
        loadStoreItems(root, "backgrounds")

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    private fun loadStoreItems(
        root: LinearLayout,
        collection: String
    ) {
        val loading = text("Loading...", 14, muted)
        root.addView(loading)

        db.collection("store").document(collection)
            .collection("items")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->

                root.removeView(loading)

                if (result.isEmpty) {
                    root.addView(text("No items available", 14, muted))
                    return@addOnSuccessListener
                }

                result.documents.forEach { doc ->
                    val itemCard = card()
                    val title = doc.getString("name") ?: "Store Item"
                    val price = doc.getLong("price") ?: 0L

                    itemCard.addView(
                        text(title, 18, darkPurple, true)
                    )
                    itemCard.addView(
                        text("Price: $price coins", 14, ink)
                    )
                    itemCard.addView(
                        text("Preview URL: ${doc.getString("imageUrl") ?: "Not available"}", 12, muted)
                    )

                    itemCard.addView(button("VIEW ITEM") {
                        informationScreen(
                            title,
                            "Price: $price coins\n\nPurchases require verified server-side processing."
                        )
                    })

                    root.addView(itemCard)
                }
            }
            .addOnFailureListener {
                loading.text = "Unable to load store items"
            }
    }

    // ---------------- WALLET ----------------

    private fun walletScreen() {
        val root = screen()
        root.addView(heading("Wallet"))

        val card = card()
        card.addView(text("Wallet Balance", 18, darkPurple, true))
        card.addView(
            text(
                "Coins: ${accountData["coins"] ?: 0}",
                18,
                ink
            )
        )
        card.addView(
            text(
                "Black Diamonds: ${accountData["blackDiamonds"] ?: 0}",
                18,
                ink
            )
        )

        root.addView(card)

        root.addView(button("RECHARGE HISTORY") {
            historyScreen("rechargeHistory")
        })

        root.addView(button("INCOME HISTORY") {
            historyScreen("incomeHistory")
        })

        root.addView(button("TRANSFER HISTORY") {
            historyScreen("transferHistory")
        })

        root.addView(button("WITHDRAWAL HISTORY") {
            historyScreen("withdrawalHistory")
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- WITHDRAWAL ----------------

    private fun withdrawalScreen() {
        val root = screen()
        root.addView(heading("User Withdrawal"))

        val card = card()

        val amount = input("Enter withdrawal amount")
        amount.inputType = InputType.TYPE_CLASS_NUMBER

        val method = Spinner(this)
        method.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Easypaisa", "JazzCash", "Bank")
        )

        val account = input("Payment account number")

        card.addView(label("AMOUNT"))
        card.addView(amount)
        card.addView(label("PAYMENT METHOD"))
        card.addView(method)
        card.addView(label("ACCOUNT NUMBER"))
        card.addView(account)

        root.addView(card)

        root.addView(button("SUBMIT WITHDRAWAL REQUEST") {

            val value = amount.text.toString().toLongOrNull()
            val accountNumber = account.text.toString().trim()

            if (value == null || value <= 0 || accountNumber.isBlank()) {
                toast("Enter valid amount and account details")
                return@button
            }

            val request = db.collection("withdrawalRequests").document()

            val data = hashMapOf<String, Any>(
                "requestId" to request.id,
                "uid" to userId(),
                "userName" to savedName,
                "amount" to value,
                "paymentMethod" to method.selectedItem.toString(),
                "accountNumber" to accountNumber,
                "status" to "Pending",
                "sellerId" to (accountData["assignedSellerId"] ?: ""),
                "createdAt" to FieldValue.serverTimestamp()
            )

            request.set(data)
                .addOnSuccessListener {
                    toast("Withdrawal request submitted")
                    informationScreen(
                        "Withdrawal Submitted",
                        "Request ID:\n${request.id}\n\nStatus: Pending\n\nYour assigned Coins Seller will review the request and forward it to Owner."
                    )
                }
                .addOnFailureListener {
                    toast(it.message ?: "Request failed")
                }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- PAYMENT ACCOUNTS ----------------

    private fun paymentScreen(type: String) {
        val root = screen()
        root.addView(heading(type))

        val card = card()

        val holder = input("Account Holder Name")
        val number = input(
            if (type == "Bank") "Account Number / IBAN"
            else "Mobile Number"
        )

        card.addView(label("ACCOUNT HOLDER"))
        card.addView(holder)
        card.addView(label("ACCOUNT NUMBER"))
        card.addView(number)

        root.addView(card)

        root.addView(button("SAVE ACCOUNT") {
            val h = holder.text.toString().trim()
            val n = number.text.toString().trim()

            if (h.isBlank() || n.isBlank()) {
                toast("Complete account details")
                return@button
            }

            userRef()
                .collection("paymentAccounts")
                .document(type.lowercase(Locale.US))
                .set(
                    mapOf(
                        "type" to type,
                        "holderName" to h,
                        "accountNumber" to n,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                .addOnSuccessListener {
                    toast("$type account saved")
                    showProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Account save failed")
                }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- APPLICATIONS ----------------

    private fun submitScreen() {
        val root = screen()
        root.addView(heading("Submit"))

        listOf(
            "Profile Verification",
            "BSD Application",
            "BD Application",
            "Department Application",
            "Agency Application",
            "Complaint"
        ).forEach { item ->
            root.addView(button(item) {
                applicationScreen(item)
            })
        }

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    private fun applicationScreen(type: String) {
        val root = screen()
        root.addView(heading(type))

        val card = card()
        val name = input("Applicant Name")
        name.setText(savedName)

        val code = input(
            when (type) {
                "BSD" -> "Official Employee Code"
                "BD" -> "BSD Code"
                else -> "BD Code"
            }
        )

        val details = input("Additional Details")

        card.addView(label("NAME"))
        card.addView(name)
        card.addView(label("REQUIRED CODE"))
        card.addView(code)
        card.addView(label("DETAILS"))
        card.addView(details)

        root.addView(card)

        root.addView(button("SUBMIT APPLICATION") {
            val n = name.text.toString().trim()
            val c = code.text.toString().trim()

            if (n.isBlank() || c.isBlank()) {
                toast("Name and required code are needed")
                return@button
            }

            val ref = db.collection("applications").document()

            val data = hashMapOf<String, Any>(
                "applicationId" to ref.id,
                "uid" to userId(),
                "name" to n,
                "type" to type,
                "requiredCode" to c,
                "details" to details.text.toString().trim(),
                "status" to "Pending",
                "createdAt" to FieldValue.serverTimestamp()
            )

            ref.set(data)
                .addOnSuccessListener {
                    toast("Application submitted")
                    showProfile()
                }
                .addOnFailureListener {
                    toast(it.message ?: "Application failed")
                }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- FOLLOWERS / FOLLOWING ----------------

    private fun listScreen(collection: String) {
        val root = screen()
        root.addView(heading(collection.replaceFirstChar { it.uppercase() }))

        val status = text("Loading...", 15, muted)
        root.addView(status)

        userRef().collection(collection).get()
            .addOnSuccessListener { result ->
                root.removeView(status)

                if (result.isEmpty) {
                    root.addView(text("No records available", 15, muted))
                } else {
                    result.documents.forEach { doc ->
                        val item = card()
                        item.addView(
                            text(
                                doc.getString("name") ?: doc.id,
                                17,
                                darkPurple,
                                true
                            )
                        )
                        root.addView(item)
                    }
                }
            }
            .addOnFailureListener {
                status.text = "Unable to load records"
            }

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- HISTORY ----------------

    private fun historyScreen(collection: String) {
        val root = screen()
        root.addView(heading(collection))

        val loading = text("Loading history...", 15, muted)
        root.addView(loading)

        db.collection(collection)
            .whereEqualTo("uid", userId())
            .get()
            .addOnSuccessListener { result ->
                root.removeView(loading)

                if (result.isEmpty) {
                    root.addView(text("No history available", 15, muted))
                } else {
                    result.documents.forEach { doc ->
                        val item = card()
                        item.addView(text(doc.id, 14, darkPurple, true))
                        item.addView(text("Status: ${doc.getString("status") ?: "N/A"}", 14, ink))
                        item.addView(text("Amount: ${doc.get("amount") ?: "N/A"}", 14, ink))
                        root.addView(item)
                    }
                }
            }
            .addOnFailureListener {
                loading.text = "History unavailable"
            }

        root.addView(secondary("BACK") { walletScreen() })
        setContentView(scroll(root))
    }

    // ---------------- INFORMATION ----------------

    private fun loadAccountInformation(
        title: String,
        firstKey: String,
        secondKey: String,
        description: String
    ) {
        val first = accountData[firstKey]?.toString() ?: "0"
        val second = accountData[secondKey]?.toString() ?: "0"

        informationScreen(
            title,
            "$description\n\n$firstKey: $first\n$secondKey: $second"
        )
    }

    private fun informationScreen(
        title: String,
        message: String
    ) {
        val root = screen()
        root.addView(heading(title))

        val item = card()
        item.addView(text(message, 16, ink))
        root.addView(item)

        root.addView(secondary("BACK TO PROFILE") {
            showProfile()
        })

        setContentView(scroll(root))
    }

    // ---------------- NAVIGATION ----------------

    private fun bottomNavigation(selected: String): LinearLayout {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(white, dp(20))
        }

        val profile = button("PROFILE") { showProfile() }
        val events = button("EVENTS") { showEvents() }

        nav.addView(profile, LinearLayout.LayoutParams(0, dp(55), 1f))
        nav.addView(events, LinearLayout.LayoutParams(0, dp(55), 1f))

        return nav
    }

    // ---------------- UI HELPERS ----------------

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun screen(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(22), dp(18), dp(25))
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

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(18), dp(17), dp(18))
            background = rounded(white, dp(22))
            elevation = dp(5).toFloat()

            layoutParams = LinearLayout.LayoutParams(
                -1,
                -2
            ).apply {
                topMargin = dp(9)
                bottomMargin = dp(9)
            }
        }
    }

    private fun heading(value: String): TextView =
        text(value, 26, white, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
        }

    private fun subtitle(value: String): TextView =
        text(value, 14, white).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(12))
        }

    private fun label(value: String): TextView =
        text(value, 14, darkPurple, true).apply {
            setPadding(dp(4), dp(8), 0, dp(4))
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
            setPadding(dp(5), dp(6), dp(5), dp(6))
        }
    }

    private fun input(hintText: String): EditText {
        return EditText(this).apply {
            hint = hintText
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine(true)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(
                Color.rgb(250, 246, 252),
                dp(15)
            )

            layoutParams = LinearLayout.LayoutParams(
                -1,
                dp(57)
            )
        }
    }

    private fun button(
        value: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            background = gradient(purple, pink)
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                -1,
                dp(55)
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(6)
            }
        }
    }

    private fun secondary(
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

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun gradient(
        start: Int,
        end: Int
    ): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(start, end)
        ).apply {
            cornerRadius = dp(18).toFloat()
        }
    }

    private fun space(height: Int): View =
        View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(height))
        }

    private fun scroll(view: View): ScrollView =
        ScrollView(this).apply {
            isFillViewport = true
            addView(view)
        }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
