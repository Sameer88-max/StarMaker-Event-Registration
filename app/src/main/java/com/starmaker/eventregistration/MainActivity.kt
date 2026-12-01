
package com.starmaker.eventregistration

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.*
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

    private val requestCode = 7001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        functions = FirebaseFunctions.getInstance("us-central1")

        val options = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()

        googleClient = GoogleSignIn.getClient(this, options)

        if (auth.currentUser != null) {
            showHome()
        } else {
            showLogin()
        }
    }

    private fun showLogin() {
        val layout = createLayout()

        layout.addView(title("StarMaker Event Registration"))
        layout.addView(label("Welcome! Login to register for events."))

        layout.addView(Button(this).apply {
            text = "LOGIN WITH GOOGLE"

            setOnClickListener {
                startActivityForResult(
                    googleClient.signInIntent,
                    requestCode
                )
            }
        })

        setContentView(layout)
    }

    @Deprecated("Google Sign-In result callback")
    override fun onActivityResult(
        request: Int,
        result: Int,
        data: Intent?
    ) {
        super.onActivityResult(request, result, data)

        if (request == requestCode && result == Activity.RESULT_OK) {
            try {
                val account =
                    GoogleSignIn.getSignedInAccountFromIntent(data)
                        .getResult(ApiException::class.java)

                val credential =
                    GoogleAuthProvider.getCredential(
                        account.idToken,
                        null
                    )

                auth.signInWithCredential(credential)
                    .addOnSuccessListener {
                        saveUser()
                    }
                    .addOnFailureListener {
                        toast(it.message ?: "Login Failed")
                    }

            } catch (e: Exception) {
                toast(e.message ?: "Google Login Error")
            }
        }
    }

    private fun saveUser() {
        val user = auth.currentUser ?: return

        val data = hashMapOf(
            "uid" to user.uid,
            "name" to (user.displayName ?: ""),
            "email" to (user.email ?: ""),
            "profileId" to "",
            "createdAt" to System.currentTimeMillis()
        )

        db.collection("users")
            .document(user.uid)
            .set(data, SetOptions.merge())
            .addOnSuccessListener {
                showHome()
            }
            .addOnFailureListener {
                toast(it.message ?: "Profile save failed")
            }
    }

    private fun showHome() {
        val user = auth.currentUser ?: return showLogin()

        val layout = createLayout()

        layout.addView(title("STARMaker EVENTS"))
        layout.addView(label("Welcome ${user.displayName ?: "User"}"))

        val profileId = EditText(this).apply {
            hint = "StarMaker Profile ID Number"
            setSingleLine(true)
        }

        layout.addView(profileId)

        layout.addView(Button(this).apply {
            text = "SAVE PROFILE"

            setOnClickListener {
                val id = profileId.text.toString().trim()

                if (id.isEmpty()) {
                    toast("Enter Profile ID")
                    return@setOnClickListener
                }

                db.collection("users")
                    .document(user.uid)
                    .set(
                        mapOf("profileId" to id),
                        SetOptions.merge()
                    )
                    .addOnSuccessListener {
                        toast("Profile Saved")
                    }
                    .addOnFailureListener {
                        toast(it.message ?: "Profile save failed")
                    }
            }
        })

        layout.addView(title("AVAILABLE EVENTS"))

        val eventList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        layout.addView(eventList)

        db.collection("events")
            .whereEqualTo("published", true)
            .get()
            .addOnSuccessListener { result ->

                eventList.removeAllViews()

                if (result.isEmpty) {
                    eventList.addView(label("No Events Available"))
                }

                for (event in result.documents) {

                    val eventId = event.id
                    val eventName =
                        event.getString("title") ?: "Event"

                    val details =
                        event.getString("details") ?: ""

                    eventList.addView(Button(this).apply {
                        text = "$eventName\n$details\nREGISTER NOW"

                        setOnClickListener {
                            showRegistration(eventId, eventName)
                        }
                    })
                }
            }
            .addOnFailureListener {
                toast("Unable to load events")
            }

        layout.addView(Button(this).apply {
            text = "LOGOUT"

            setOnClickListener {
                auth.signOut()
                googleClient.signOut().addOnCompleteListener {
                    showLogin()
                }
            }
        })

        setContentView(ScrollView(this).apply {
            addView(layout)
        })
    }

    private fun showRegistration(
        eventId: String,
        eventName: String
    ) {
        val layout = createLayout()

        layout.addView(title("EVENT REGISTRATION"))
        layout.addView(label("Event: $eventName"))

        val name = EditText(this).apply {
            hint = "Full Name"
        }

        val profileId = EditText(this).apply {
            hint = "StarMaker Profile ID"
        }

        val category = EditText(this).apply {
            hint = "Singer Category"
        }

        val contact = EditText(this).apply {
            hint = "Contact (Optional)"
        }

        layout.addView(name)
        layout.addView(profileId)
        layout.addView(category)
        layout.addView(contact)

        val submitButton = Button(this).apply {
            text = "SUBMIT REGISTRATION"
        }

        submitButton.setOnClickListener {

            val user = auth.currentUser

            if (user == null) {
                toast("Please login first")
                showLogin()
                return@setOnClickListener
            }

            val applicantName = name.text.toString().trim()
            val applicantProfileId = profileId.text.toString().trim()
            val applicantCategory = category.text.toString().trim()
            val applicantContact = contact.text.toString().trim()

            if (applicantName.isEmpty() ||
                applicantProfileId.isEmpty()
            ) {
                toast("Please fill required details")
                return@setOnClickListener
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
                        response?.get("eventName") as? String
                            ?: eventName

                    if (registrationNumber.isNullOrBlank()) {
                        submitButton.isEnabled = true
                        submitButton.text = "SUBMIT REGISTRATION"
                        toast("Invalid server response")
                        return@addOnSuccessListener
                    }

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

                    toast(
                        error.message ?: "Registration Failed"
                    )
                }
        }

        layout.addView(submitButton)

        layout.addView(Button(this).apply {
            text = "BACK TO HOME"

            setOnClickListener {
                showHome()
            }
        })

        setContentView(ScrollView(this).apply {
            addView(layout)
        })
    }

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
        layout.addView(label("----------------------------"))

        layout.addView(label("Registration No: $number"))
        layout.addView(label("Event: $event"))
        layout.addView(label("Name: $applicant"))
        layout.addView(label("Profile ID: $profile"))
        layout.addView(label("Category: $category"))
        layout.addView(label("Date: $date"))
        layout.addView(label("Status: SUBMITTED"))

        layout.addView(label("----------------------------"))
        layout.addView(label("Thank you for registering!"))

        layout.addView(Button(this).apply {
            text = "BACK TO HOME"

            setOnClickListener {
                showHome()
            }
        })

        setContentView(ScrollView(this).apply {
            addView(layout)
        })
    }

    private fun createLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
    }

    private fun title(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 24f
            setPadding(0, 20, 0, 20)
        }
    }

    private fun label(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 16f
            setPadding(0, 10, 0, 10)
        }
    }

    private fun toast(value: String) {
        Toast.makeText(
            this,
            value,
            Toast.LENGTH_LONG
        ).show()
    }
}
