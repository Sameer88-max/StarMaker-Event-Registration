
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

initializeApp();
const db = getFirestore();

exports.submitEventRegistration = onCall(
  { region: "us-central1" },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Please login first.");
    }

    const uid = request.auth.uid;
    const data = request.data || {};

    const eventId = typeof data.eventId === "string" ? data.eventId.trim() : "";
    const applicantName = typeof data.applicantName === "string" ? data.applicantName.trim() : "";
    const profileId = typeof data.profileId === "string" ? data.profileId.trim() : "";
    const category = typeof data.category === "string" ? data.category.trim() : "";
    const contact = typeof data.contact === "string" ? data.contact.trim() : "";

    if (!eventId || eventId.length > 150 ||
        !applicantName || applicantName.length > 100 ||
        !profileId || profileId.length > 50 ||
        category.length > 60 || contact.length > 40) {
      throw new HttpsError("invalid-argument", "Please check your registration details.");
    }

    const eventRef = db.collection("events").doc(eventId);
    const counterRef = db.collection("counters").doc("registrations");

    return db.runTransaction(async (transaction) => {
      const eventSnap = await transaction.get(eventRef);

      if (!eventSnap.exists || eventSnap.get("published") !== true) {
        throw new HttpsError("failed-precondition", "Event is not available.");
      }

      const eventName = eventSnap.get("title");
      if (typeof eventName !== "string" || !eventName.trim()) {
        throw new HttpsError("failed-precondition", "Event title is missing.");
      }

      const counterSnap = await transaction.get(counterRef);
      const current = counterSnap.exists
        ? counterSnap.get("lastNumber")
        : 0;

      if (!Number.isSafeInteger(current) || current < 0) {
        throw new HttpsError("internal", "Registration counter is invalid.");
      }

      const next = current + 1;
      const registrationNumber =
        "SMER-" + String(next).padStart(6, "0");

      const registrationRef = db
        .collection("registrations")
        .doc(registrationNumber);

      transaction.set(counterRef, { lastNumber: next }, { merge: true });

      transaction.create(registrationRef, {
        registrationNumber,
        eventId,
        eventName: eventName.trim(),
        uid,
        applicantName,
        profileId,
        category,
        contact,
        submittedAt: FieldValue.serverTimestamp(),
        status: "Submitted"
      });

      return {
        registrationNumber,
        eventName: eventName.trim()
      };
    });
  }
);
