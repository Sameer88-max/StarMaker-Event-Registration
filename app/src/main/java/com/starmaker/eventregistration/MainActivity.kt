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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var googleClient: com.google.android.gms.auth.api.signin.GoogleSignInClient

    private var eventsListener: ListenerRegistration? = null
    private var pendingName = ""
    private var savedName = "User"
    private var savedGender = "Prefer Not to Say"
    private var accountData = hashMapOf<String, Any>()

    private val googleRequestCode = 7001

    private val purple = Color.rgb(112, 55, 218)
    private val pink = Color.rgb(208, 76, 198)
    private val darkPurple = Color.rgb(70, 25, 120)
    private val ink = Color.rgb(42, 35, 65)
    private val muted = Color.rgb(125, 113, 140)
    private val pale = Color.rgb(247, 244, 252)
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

        val form = card()
        val name = input("Full Name")
        val email = input("Email Address")
        email.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS

        val password = input("Password")
        password.inputType =
            InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD

        form.addView(label("NAME"))
        form.addView(name)
        form.addView(label("EMAIL"))
        form.addView(email)
        form.addView(label("PASSWORD"))
        form.addView(password)

        form.addView(button("LOGIN") {
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (e.isBlank() || p.isBlank()) {
                toast("Enter email and password")
                return@button
            }

            auth.signInWithEmailAndPassword(e, p)
                .addOnSuccessListener { loadProfile() }
                .addOnFailureListener {
                    toast(it.message ?: "Login failed")
                }
        })

        form.addView(button("CREATE ACCOUNT") {
            val n = name.text.toString().trim()
            val e = email.text.toString().trim()
            val p = password.text.toString()

            if (n.isBlank() || e.isBlank() || p.length < 6) {
                toast("Enter name, email and minimum 6 character password")
                return@button
            }

            pendingName = n

            auth.createUserWithEmailAndPassword(e, p)
                .addOnSuccessListener { createUser() }
                .addOnFailureListener {
                    toast(it.message ?: "Account creation failed")
                }
        })

        form.addView(button("CONTINUE WITH GOOGLE") {
            startActivityForResult(
                googleClient.signInIntent,
                googleRequestCode
            )
        })

        form.addView(button("FORGOT PASSWORD") {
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

        root.addView(form)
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

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(20))
        }

        val scroller = ScrollView(this)
        scroller.addView(eventList)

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

                if (isFinishing || isDestroyed) {
                    return@addSnapshotListener
                }

                eventList.removeAllViews()

                if (error != null) {
                    eventList.addView(
                        text("Unable to load events", 15, muted)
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

                    val eventCard = card()

                    eventCard.addView(
                        text(title, 21, darkPurple, true)
                    )

                    listOf(
                        "Date" to doc.getString("date"),
                        "Time" to doc.getString("time"),
                        "Venue" to doc.getString("venue"),
                        "Host" to doc.getString("host"),
                        "Details" to doc.getString("details")
                    ).forEach { pair ->
                        if (!pair.second.isNullOrBlank()) {
                            eventCard.addView(
                                text(
                                    "${pair.first}: ${pair.second}",
                                    14,
                                    ink
                                )
                            )
                        }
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

        val root = screen()
        root.addView(heading("Event Registration"))
        root.addView(subtitle(eventName))

        val form = card()
        val name = input("Applicant Name")
        name.setText(savedName)

        val profileId = input("StarMaker ID Number")
        val level = input("ID Level")
        level.inputType = InputType.TYPE_CLASS_NUMBER

        val room = input("Room Number")

        form.addView(label("USER NAME"))
        form.addView(name)
        form.addView(label("STAMAKER ID"))
        form.addView(profileId)
        form.addView(label("ID LEVEL"))
        form.addView(level)
        form.addView(label("ROOM NUMBER"))
        form.addView(room)

        root.addView(form)

        root.addView(button("SUBMIT REGISTRATION") {
            val n = name.text.toString().trim()
            val sid = profileId.text.toString().trim()

            if (n.isBlank() || sid.isBlank()) {
                toast("Enter name and StarMaker ID")
                return@button
            }

            val ref = db.collection("registrations").document()
            val number =
                "SMER-" + ref.id.take(10).uppercase(Locale.US)

            val data = hashMapOf<String, Any>(
                "registrationNumber" to number,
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
                    toast("Registration submitted: $number")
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

    // ---------------- STARMAKER PROFILE ----------------

    private fun showProfile() {
        stopListener()

        val user = auth.currentUser ?: return

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(25), dp(18), dp(25))
            background = gradient(
                Color.rgb(65, 30, 130),
                Color.rgb(155, 65, 190)
            )
        }

        header.addView(
            text("MY PROFILE", 22, white, true).apply {
                gravity = Gravity.CENTER
            }
        )

        val avatar = TextView(this).apply {
            text = savedName.firstOrNull()
                ?.uppercaseChar()?.toString() ?: "U"
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(105, 65, 175),
                dp(60)
            )
            layoutParams = LinearLayout.LayoutParams(
                dp(92), dp(92)
            ).apply {
                topMargin = dp(15)
                bottomMargin = dp(10)
            }
        }

        header.addView(avatar)

        header.addView(
            text(savedName, 23, white, true).apply {
                gravity = Gravity.CENTER
            }
        )

        header.addView(
            text("StarMaker Member", 14, white).apply {
                gravity = Gravity.CENTER
            }
        )

        header.addView(
            text("UID: ${user.uid}", 12, white).apply {
                gravity = Gravity.CENTER
            }
        )

        header.addView(
            text(user.email ?: "", 13, white).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(header)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(20))
        }

        // Profile statistics
        val stats = card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun stat(title: String, value: String) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }

            col.addView(
                text(value, 19, darkPurple, true).apply {
                    gravity = Gravity.CENTER
                }
            )

            col.addView(
                text(title, 12, muted).apply {
                    gravity = Gravity.CENTER
                }
            )

            stats.addView(
                col,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        stat(
            "Following",
            accountData["followingCount"]?.toString() ?: "0"
        )
        stat(
            "Followers",
            accountData["followersCount"]?.toString() ?: "0"
        )
        stat(
            "ID Level",
            accountData["idLevel"]?.toString() ?: "1"
        )

        content.addView(stats)

        // Wallet card
        val wallet = card()

        wallet.addView(
            text("MY WALLET", 17, darkPurple, true)
        )

        val balances = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun balance(title: String, value: String) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(8), dp(5), dp(8))
            }

            col.addView(text(title, 13, muted))
            col.addView(text(value, 19, ink, true))

            balances.addView(
                col,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        balance(
            "Coins",
            (accountData["coins"]
                ?: accountData["coinBalance"] ?: 0).toString()
        )

        balance(
            "Black Diamonds",
            (accountData["blackDiamonds"]
                ?: accountData["diamondBalance"] ?: 0).toString()
        )

        wallet.addView(balances)

        wallet.addView(button("OPEN WALLET") {
            walletScreen()
        })

        content.addView(wallet)

        // Menu groups
        addProfileGroup(
            content,
            "ACCOUNT",
            listOf(
                "👤  Name",
                "🆔  ID Number",
                "⭐  ID Level",
                "👑  VIP",
                "⚧️  Gender"
            )
        )

        addProfileGroup(
            content,
            "SOCIAL",
            listOf(
                "➡️  Following",
                "👥  Followers"
            )
        )

        addProfileGroup(
            content,
            "STORE & WALLET",
            listOf(
                "🛍️  Store",
                "🪙  Coins",
                "💎  Black Diamonds",
                "💸  Withdrawal",
                "👛  Wallet"
            )
        )

        addProfileGroup(
            content,
            "PAYMENT ACCOUNTS",
            listOf(
                "💚  Easypaisa",
                "❤️  JazzCash",
                "🏦  Accounts"
            )
        )

        addProfileGroup(
            content,
            "APPLICATIONS",
            listOf(
                "✅  Submit",
                "🏢  Department",
                "🎖️  BSD"
            )
        )

        // Coins Seller access is granted from owner panel.
        val sellerAccess =
            accountData["coinSellerAccess"] == true

        if (sellerAccess) {
            content.addView(
                text("SELLER CENTER", 16, darkPurple, true)
            )

            content.addView(button("🪙  COINS SELLER DASHBOARD") {
                sellerDashboard()
            })
        }

        content.addView(button("LOG OUT") {
            stopListener()
            auth.signOut()
            googleClient.signOut()
            showLogin()
        })

        root.addView(
            ScrollView(this).apply {
                isFillViewport = true
                addView(content)
            },
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        root.addView(bottomNavigation("Profile"))
        setContentView(root)
    }

    private fun addProfileGroup(
        parent: LinearLayout,
        title: String,
        items: List<String>
    ) {
        parent.addView(
            text(title, 16, darkPurple, true)
        )

        items.forEach { item ->
            parent.addView(button(item) {
                openSection(
                    item.substringAfter("  ").trim()
                )
            })
        }
    }

    // ---------------- ACCOUNT SECTIONS ----------------

    private fun openSection(section: String) {
        stopListener()

        when (section) {
            "Name" -> nameScreen()
            "ID Number" -> informationScreen(
                "ID Number",
                "Your permanent account ID:\n${userId()}"
            )
            "ID Level" -> loadAccountInformation(
                "ID Level", "idLevel", "exp"
            )
            "VIP" -> loadAccountInformation(
                "VIP", "vipStatus", "vipExpiry"
            )
            "Following" -> listScreen("following")
            "Followers" -> listScreen("followers")
            "Gender" -> genderScreen()
            "Store" -> storeScreen()
            "Wallet" -> walletScreen()
            "Coins" -> loadAccountInformation(
                "Coins", "coins", "coinBalance"
            )
            "Black Diamonds" -> loadAccountInformation(
                "Black Diamonds", "blackDiamonds", "diamondBalance"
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

        val form = card()
        val name = input("Enter your name")
        name.setText(savedName)

        form.addView(label("DISPLAY NAME"))
        form.addView(name)
        root.addView(form)

        root.addView(button("SAVE NAME") {
            val value = name.text.toString().trim()

            if (value.isBlank() || value.length > 100) {
                toast("Enter a valid name")
                return@button
            }

            userRef().update("name", value)
                .addOnSuccessListener {
                    savedName = value
                    accountData["name"] = value
                    toast("Name updated")
                    showProfile()
                }
                .addOnFailureListener {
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

        val form = card()
        val choices = listOf(
            "Male", "Female", "Other", "Prefer Not to Say"
        )

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            choices
        )

        val selected = choices.indexOf(savedGender)
        if (selected >= 0) spinner.setSelection(selected)

        form.addView(label("SELECT GENDER"))
        form.addView(spinner)
        root.addView(form)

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
                        text(
                            "Preview: ${doc.getString("imageUrl") ?: "Not available"}",
                            12,
                            muted
                        )
                    )

                    itemCard.addView(button("VIEW ITEM") {
                        informationScreen(
                            title,
                            "Price: $price coins\n\nPurchases require verified payment processing."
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

        val wallet = card()
        wallet.addView(
            text("Wallet Balance", 18, darkPurple, true)
        )
        wallet.addView(
            text(
                "Coins: ${accountData["coins"] ?: 0}",
                18,
                ink
            )
        )
        wallet.addView(
            text(
                "Black Diamonds: ${accountData["blackDiamonds"] ?: 0}",
                18,
                ink
            )
        )

        root.addView(wallet)

        listOf(
            "rechargeHistory" to "RECHARGE HISTORY",
            "incomeHistory" to "INCOME HISTORY",
            "transferHistory" to "TRANSFER HISTORY",
            "withdrawalHistory" to "WITHDRAWAL HISTORY"
        ).forEach { item ->
            root.addView(button(item.second) {
                historyScreen(item.first)
            })
        }

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- WITHDRAWAL ----------------

    private fun withdrawalScreen() {
        val root = screen()
        root.addView(heading("User Withdrawal"))

        val form = card()
        val amount = input("Enter withdrawal amount")
        amount.inputType = InputType.TYPE_CLASS_NUMBER

        val method = Spinner(this)
        method.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Easypaisa", "JazzCash", "Bank")
        )

        val account = input("Payment account number")

        form.addView(label("AMOUNT"))
        form.addView(amount)
        form.addView(label("PAYMENT METHOD"))
        form.addView(method)
        form.addView(label("ACCOUNT NUMBER"))
        form.addView(account)

        root.addView(form)

        root.addView(button("SUBMIT WITHDRAWAL REQUEST") {
            val value = amount.text.toString().toLongOrNull()
            val accountNumber = account.text.toString().trim()

            if (value == null || value <= 0 || accountNumber.isBlank()) {
                toast("Enter valid amount and account details")
                return@button
            }

            val request =
                db.collection("withdrawalRequests").document()

            val now = Date()
            val dateTime = SimpleDateFormat(
                "dd-MM-yyyy hh:mm a",
                Locale.getDefault()
            ).format(now)

            val data = hashMapOf<String, Any>(
                "requestId" to request.id,
                "uid" to userId(),
                "userName" to savedName,
                "amount" to value,
                "paymentMethod" to method.selectedItem.toString(),
                "accountNumber" to accountNumber,
                "status" to "Pending",
                "sellerId" to (accountData["assignedSellerId"] ?: ""),
                "createdAt" to FieldValue.serverTimestamp(),
                "submittedDateTime" to dateTime
            )

            request.set(data)
                .addOnSuccessListener {
                    informationScreen(
                        "Withdrawal Slip",
                        "Request ID:\n${request.id}\n\n" +
                            "Name: $savedName\n" +
                            "Amount: $value\n" +
                            "Method: ${method.selectedItem}\n" +
                            "Account: $accountNumber\n" +
                            "Date & Time: $dateTime\n\n" +
                            "Status: Pending\n\n" +
                            "Your assigned Coins Seller will review this request."
                    )
                }
                .addOnFailureListener {
                    toast(it.message ?: "Request failed")
                }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- SELLER DASHBOARD ----------------

    private fun sellerDashboard() {
        val root = screen()
        root.addView(heading("Coins Seller"))
        root.addView(subtitle("SELLER DASHBOARD"))

        if (accountData["coinSellerAccess"] != true) {
            informationScreen(
                "Access Denied",
                "Coins Seller access has not been granted by Owner."
            )
            return
        }

        val form = card()
        val targetId = input("Enter User ID")
        val amount = input("Enter Coins Amount")
        amount.inputType = InputType.TYPE_CLASS_NUMBER

        form.addView(label("CUSTOMER USER ID"))
        form.addView(targetId)
        form.addView(label("COINS AMOUNT"))
        form.addView(amount)
        root.addView(form)

        root.addView(button("SELL COINS") {
            val uid = targetId.text.toString().trim()
            val coins = amount.text.toString().toLongOrNull()

            if (uid.isBlank() || coins == null || coins <= 0) {
                toast("Enter valid User ID and coin amount")
                return@button
            }

            if (uid == userId()) {
                toast("You cannot sell coins to your own account")
                return@button
            }

            val customer = db.collection("users").document(uid)
            val sale = db.collection("coinSales").document()

            db.runTransaction { transaction ->
                val customerDoc = transaction.get(customer)
                if (!customerDoc.exists()) {
                    throw IllegalStateException("Customer not found")
                }

                transaction.update(
                    customer,
                    "coins",
                    FieldValue.increment(coins)
                )

                transaction.set(
                    sale,
                    mapOf(
                        "saleId" to sale.id,
                        "sellerId" to userId(),
                        "customerId" to uid,
                        "amount" to coins,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.addOnSuccessListener {
                toast("Coin sale submitted")
                targetId.setText("")
                amount.setText("")
            }.addOnFailureListener {
                toast(it.message ?: "Coin sale failed")
            }
        })

        root.addView(button("MY SELLER WITHDRAWAL") {
            sellerWithdrawalScreen()
        })

        root.addView(secondary("BACK TO PROFILE") {
            showProfile()
        })

        setContentView(scroll(root))
    }

    private fun sellerWithdrawalScreen() {
        val root = screen()
        root.addView(heading("Seller Withdrawal"))

        val form = card()
        val amount = input("Enter withdrawal amount")
        amount.inputType = InputType.TYPE_CLASS_NUMBER

        val details = input("Payment account details")

        form.addView(label("AMOUNT"))
        form.addView(amount)
        form.addView(label("PAYMENT ACCOUNT"))
        form.addView(details)
        root.addView(form)

        root.addView(button("APPLY WITHDRAWAL") {
            val value = amount.text.toString().toLongOrNull()
            val account = details.text.toString().trim()

            if (value == null || value <= 0 || account.isBlank()) {
                toast("Enter valid amount and account details")
                return@button
            }

            val ref = db.collection("sellerWithdrawals").document()

            ref.set(
                mapOf(
                    "requestId" to ref.id,
                    "sellerId" to userId(),
                    "amount" to value,
                    "accountDetails" to account,
                    "status" to "Pending",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener {
                informationScreen(
                    "Seller Withdrawal Slip",
                    "Request ID: ${ref.id}\n\n" +
                        "Amount: $value\n" +
                        "Date & Time: ${SimpleDateFormat(
                            "dd-MM-yyyy hh:mm a",
                            Locale.getDefault()
                        ).format(Date())}\n\nStatus: Pending"
                )
            }.addOnFailureListener {
                toast(it.message ?: "Withdrawal failed")
            }
        })

        root.addView(secondary("BACK") { sellerDashboard() })
        setContentView(scroll(root))
    }

    // ---------------- PAYMENT ACCOUNTS ----------------

    private fun paymentScreen(type: String) {
        val root = screen()
        root.addView(heading(type))

        val form = card()
        val holder = input("Account Holder Name")
        val number = input(
            if (type == "Bank") "Account Number / IBAN"
            else "Mobile Number"
        )

        form.addView(label("ACCOUNT HOLDER"))
        form.addView(holder)
        form.addView(label("ACCOUNT NUMBER"))
        form.addView(number)
        root.addView(form)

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

        val form = card()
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

        form.addView(label("NAME"))
        form.addView(name)
        form.addView(label("REQUIRED CODE"))
        form.addView(code)
        form.addView(label("DETAILS"))
        form.addView(details)
        root.addView(form)

        root.addView(button("SUBMIT APPLICATION") {
            val n = name.text.toString().trim()
            val c = code.text.toString().trim()

            if (n.isBlank() || c.isBlank()) {
                toast("Name and required code are needed")
                return@button
            }

            val ref = db.collection("applications").document()

            ref.set(
                mapOf(
                    "applicationId" to ref.id,
                    "uid" to userId(),
                    "name" to n,
                    "type" to type,
                    "requiredCode" to c,
                    "details" to details.text.toString().trim(),
                    "status" to "Pending",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).addOnSuccessListener {
                toast("Application submitted")
                showProfile()
            }.addOnFailureListener {
                toast(it.message ?: "Application failed")
            }
        })

        root.addView(secondary("BACK") { showProfile() })
        setContentView(scroll(root))
    }

    // ---------------- FOLLOWERS / FOLLOWING ----------------

    private fun listScreen(collection: String) {
        val root = screen()
        root.addView(
            heading(collection.replaceFirstChar { it.uppercase() })
        )

        val status = text("Loading...", 15, muted)
        root.addView(status)

        userRef().collection(collection).get()
            .addOnSuccessListener { result ->
                root.removeView(status)

                if (result.isEmpty) {
                    root.addView(
                        text("No records available", 15, muted)
                    )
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
                    root.addView(
                        text("No history available", 15, muted)
                    )
                } else {
                    result.documents.forEach { doc ->
                        val item = card()
                        item.addView(
                            text(doc.id, 14, darkPurple, true)
                        )
                        item.addView(
                            text(
                                "Status: ${doc.getString("status") ?: "N/A"}",
                                14,
                                ink
                            )
                        )
                        item.addView(
                            text(
                                "Amount: ${doc.get("amount") ?: "N/A"}",
                                14,
                                ink
                            )
                        )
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
        secondKey: String
    ) {
        val first = accountData[firstKey]?.toString() ?: "0"
        val second = accountData[secondKey]?.toString() ?: "0"

        informationScreen(
            title,
            "$firstKey: $first\n\n$secondKey: $second"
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

        val profile = button(
            if (selected == "Profile") "● PROFILE" else "PROFILE"
        ) {
            showProfile()
        }

        val events = button(
            if (selected == "Events") "● EVENTS" else "EVENTS"
        ) {
            showEvents()
        }

        nav.addView(
            profile,
            LinearLayout.LayoutParams(0, dp(55), 1f)
        )

        nav.addView(
            events,
            LinearLayout.LayoutParams(0, dp(55), 1f)
        )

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
            elevation = dp(4).toFloat()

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
            cornerRadius = radius.toFloat()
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
            layoutParams = LinearLayout.LayoutParams(
                1,
                dp(height)
            )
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
