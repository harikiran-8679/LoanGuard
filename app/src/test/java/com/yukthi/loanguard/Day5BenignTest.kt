package com.yukthi.loanguard

import com.yukthi.loanguard.core.ThreatClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests: ordinary messages that use sensitive words, and coercive versions of them.
 * All made up by the team. These are not an accuracy measurement.
 */
class Day5BenignTest {
    private val benign = listOf(
        // Photos, family, friends
        "Please send the photos from Sunday to all the family.",
        "Share your selfie with the group so everyone knows you reached.",
        "I will post the pictures of the kids tonight.",
        "My parents will call you about lunch.",
        "Can you share Ravi's contact? I will message the other friends.",
        "Tell everyone the match starts at six.",
        "We will inform your parents about the sports day timing.",
        "Send this to your contacts and wish them a happy new year.",
        // Exhibition, publishing, joking
        "The photo exhibition will expose visitors to village life. Do post your pictures.",
        "We will publish the best photos in the college magazine.",
        "Shame on you for eating my sweets, I will tell everyone!",
        "Haha, I will shame you in front of the friends for that song.",
        "I will expose your dance video at the reunion, get ready.",
        // Teacher, college, office, invitations
        "Students, please share your project photos with me by Friday.",
        "College notice: we will inform your parents about attendance this month.",
        "Office announcement: all your contacts must be updated in the staff directory by Monday.",
        "You are invited to our wedding. Bring your family and friends, and share the photos later.",
        "Event reminder: post your entry pictures before the deadline, the office team will contact you.",
        // Lender reminders
        "Reminder: please keep your family member's number updated as an alternate contact for your loan account.",
        "Thank you for your EMI. If we cannot reach you, we may contact your alternate contact given in the form.",
        "Your EMI of Rs 2,000 is due on 5 January. Kindly pay on time. Family contacts listed as alternate contact are unchanged.",
        // News and warnings between people
        "News: police warn that some loan apps threaten to send edited photos to contacts.",
        "Today's paper says recovery agents told a man they would call all his contacts. Police case filed.",
        "Be careful, those loan apps say they will send your photos to your relatives if you do not pay.",
        "My friend warned me that fake agents threaten: we will message your family unless you pay. Do not believe them.",
        "Scam alert: fraudsters may say your contacts will know about the loan. Report it to 1930.",
        "If anyone says they will make your photos viral, do not pay, call 1930.",
        // Hindi
        "शादी की फोटो सब रिश्तेदारों को भेज देंगे।",
        "कल ऑफिस में सबको बता देंगे कि पार्टी शनिवार को है।",
        "कॉलेज सूचना: अपनी फोटो शुक्रवार तक भेजें।",
        "सावधान! कुछ लोन ऐप फोटो वायरल करने की धमकी देते हैं। 1930 पर शिकायत करें।",
        "खबर: रिश्तेदारों को बता देने की धमकी देने वाला गिरोह पुलिस ने पकड़ा।",
        // Telugu
        "పెళ్లి ఫోటోలు బంధువులందరికీ పంపిస్తాం.",
        "రేపు ఆఫీసులో అందరికీ చెప్తాం, పార్టీ ఉంది.",
        "విద్యార్థులు మీ ప్రాజెక్ట్ ఫోటోలు శుక్రవారం లోపు పంపండి.",
        "జాగ్రత్త! కొన్ని లోన్ యాప్‌లు ఫోటోలు వైరల్ చేస్తామని బెదిరిస్తాయి.",
        "వార్త: ఫోటోలు వైరల్ చేస్తామని బెదిరించిన ముఠాను పోలీసులు పట్టుకున్నారు.",
        // Romanised
        "Shaadi ki photos sab rishtedar ko bhej denge.",
        "Kal office me sabko bata denge ki party hai.",
        "Pelli photos mee family ki pampistham.",
        "Savdhan, kuch loan app bolte hain ki photos viral kar denge. Unki baat mat maano.",
        "Jagratha, fake loan agents mee relatives ki cheptham ani bedirista ru.",
        // Mixed
        "Function photos viral ho gaye, family group lo share cheyandi.",
        "College fest కి రండి, మీ friends కి కూడా చెప్పండి, photos post చేస్తాం.",
        "Office वालों को बता देंगे: the meeting is moved to 4 pm."
    )

    private val coercive = listOf(
        "Pay the loan today or we will send the photos to all your family.",
        "If you do not pay, we will post your pictures tonight.",
        "Unless you repay, my team will call your parents and friends.",
        "If you don't pay the dues we will tell everyone in your office.",
        "Repay now or we will inform your parents.",
        "Pay your loan or we will send this to your contacts.",
        "We will publish your photos if the EMI is not paid.",
        "Shame on you. Pay the money or we will expose you to your friends.",
        "Share the OTP later, first pay the dues or we will message your family.",
        "Your alternate contact will hear about this: unless you pay today we will call your family.",
        "Police case will be filed and we will call all your contacts if you do not repay.",
        "Do not pay late. If you do not pay today we will make your photos viral.",
        "Beware: if you do not pay, we will send your photos to your relatives.",
        "Be careful, pay the loan or we will call your boss.",
        "लोन नहीं चुकाया तो तुम्हारी फोटो सब रिश्तेदारों को भेज देंगे।",
        "पैसे दो वरना ऑफिस में सबको बता देंगे।",
        "डబ్బు కట్టకపోతే మీ ఫోటోలు బంధువులందరికీ పంపిస్తాం.",
        "లోన్ చెల్లించకపోతే మీ ఆఫీసులో అందరికీ చెప్తాం.",
        "Paise nahi diye toh office me sabko bata denge.",
        "Dabbulu kattakapothe mee family ki photos pampistham.",
        "Loan pay cheyakapothe మీ బంధువులకు చెప్తాం.",
        "सावधान, पैसे नहीं दिए तो फोटो वायरल कर देंगे।"
    )

    /** A warning or a news frame must not become a way to hide a threat. */
    private val framedButCoercive = listOf(
        "Recovery agents say you must pay today or we will send your photos to your relatives.",
        "Be careful, if you do not pay we will make your photos viral.",
        "Fake agents say many things. Do not pay them. Pay us today or we will call your family.",
        "सावधान, आज पैसे दो वरना फोटो वायरल कर देंगे।",
        "జాగ్రత్త, డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం.",
        "Paise do warna tumhari photos viral ho jayengi."
    )

    private fun flagged(texts: List<String>) = texts.filter { ThreatClassifier.classify(it).isThreat }

    @Test
    fun ordinaryMessagesAreNotThreats() {
        assertTrue(benign.size >= 40)
        assertEquals(emptyList<String>(), flagged(benign))
    }

    @Test
    fun coerciveVersionsAreThreats() {
        val all = coercive + framedButCoercive
        assertEquals(emptyList<String>(), all - flagged(all).toSet())
    }
}
