package com.example.ui.i18n

import com.example.data.model.AppLanguage
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload

object MedicineBnLocalizer {

    fun localizeDosageForm(form: String, language: AppLanguage): String {
        if (language != AppLanguage.BN) return form
        return when (form.trim().lowercase()) {
            "tablet" -> "ট্যাবলেট"
            "capsule" -> "ক্যাপসুল"
            "chewable tablet" -> "চিবিয়ে খাওয়ার ট্যাবলেট"
            "extended release tablet" -> "এক্সটেন্ডেড রিলিজ ট্যাবলেট"
            "pediatric granules" -> "পেডিয়াট্রিক গ্র্যানিউলস"
            "syrup" -> "সিরাপ"
            "suspension" -> "সাসপেনশন"
            "inhaler" -> "ইনহেলার"
            "sachet" -> "স্যাশে"
            else -> form
        }
    }

    fun localizeTherapeuticClass(cls: String, language: AppLanguage): String {
        if (language != AppLanguage.BN) return cls
        val lower = cls.lowercase()
        return when {
            lower.contains("leukotriene") -> "লিউকোট্রিয়েন রিসেপ্টর অ্যান্টাগনিস্ট (অ্যাজমা/অ্যালার্জি)"
            lower.contains("proton pump") -> "প্রোটন পাম্প ইনহিবিটর (গ্যাস্ট্রিক)"
            lower.contains("analgesic & antipyretic combination") -> "ব্যথানাশক ও জ্বরনাশক কম্বিনেশন"
            lower.contains("analgesic") -> "ব্যথানাশক ও জ্বরনাশক"
            lower.contains("non-sedating antihistamine") -> "ঘুমহীন অ্যান্টিহিস্টামিন (অ্যালার্জি)"
            lower.contains("antihistamine") -> "অ্যান্টিহিস্টামিন (অ্যালার্জি)"
            lower.contains("macrolide") -> "ম্যাক্রোলাইড অ্যান্টিবায়োটিক"
            lower.contains("cephalosporin") -> "৩য় প্রজন্মের সেফালোস্পোরিন অ্যান্টিবায়োটিক"
            lower.contains("fluoroquinolone") -> "ফ্লুরোকুইনোলোন অ্যান্টিবায়োটিক"
            lower.contains("nitroimidazole") -> "নাইট্রোইমিডাজল অ্যান্টিবায়োটিক ও অ্যান্টিপ্রোটোজোয়াল"
            lower.contains("penicillin") -> "পেনিসিলিন অ্যান্টিবায়োটিক"
            lower.contains("prokinetic") -> "প্রোকাইনেটিক ও বমি প্রতিরোধক"
            lower.contains("arb") -> "উচ্চ রক্তচাপ নিয়ন্ত্রক (ARB)"
            lower.contains("calcium channel") -> "উচ্চ রক্তচাপ নিয়ন্ত্রক (CCB)"
            lower.contains("biguanide") -> "ডায়াবেটিস নিয়ন্ত্রক (বাইগুয়ানাইড)"
            lower.contains("statin") -> "কোলেস্টেরল কমানোর ওষুধ (স্ট্যাটিন)"
            lower.contains("nsaid") -> "ব্যথা ও প্রদাহনাশক (NSAID)"
            lower.contains("bronchodilator") -> "ব্রঙ্কোডাইলেটর (শ্বাসকষ্ট উপশমকারী)"
            lower.contains("electrolyte") -> "স্যালাইন ও পানিশূন্যতা প্রতিরোধক"
            else -> cls
        }
    }

    fun localizePrice(mrp: String, language: AppLanguage): String {
        if (language != AppLanguage.BN) return mrp
        return mrp
            .replace("Est. ~", "প্রায় ")
            .replace("/sheet", "/পাতা")
            .replace("/strip", "/পাতা")
            .replace("/pack", "/প্যাক")
            .replace("/pc", "/পিস")
            .replace("/bottle", "/বোতল")
            .replace("/sachet", "/স্যাশে")
            .replace("/inhaler", "/ইনহেলার")
            .replace("/vial", "/ভায়াল")
            .replace("/ampoule", "/অ্যাম্পুল")
            .replace("/tube", "/টিউব")
            .replace("/drop", "/ড্রপ")
            .replace("/spray", "/স্প্রে")
            .replace("/supp", "/সাপোজিটরি")
            .replace("Price unavailable", "মূল্য অজানা")
    }

    fun localizeUses(detail: MedicineDetailPayload, language: AppLanguage): List<String> {
        if (language != AppLanguage.BN) return detail.uses
        // Only translate bundled English clinical summaries; keep live AI Bengali responses as-is.
        if (detail.uses.any { it.any { ch -> ch in '\u0980'..'\u09FF' } }) return detail.uses
        val g = detail.genericName.lowercase()
        return when {
            g.contains("montelukast") -> listOf(
                "দীর্ঘমেয়াদি অ্যাজমা বা হাঁপানি প্রতিরোধ ও নিয়ন্ত্রণে।",
                "মৌসুমি ও সারা বছরের অ্যালার্জিক রাইনাইটিস (হাঁচি, নাক বন্ধ/পানি পড়া) উপশমে।",
                "ব্যায়ামজনিত শ্বাসকষ্ট প্রতিরোধে।"
            )
            g.contains("paracetamol + caffeine") -> listOf(
                "মাথাব্যথা, মাইগ্রেন ও টেনশন হেডেকের দ্রুত উপশমে।",
                "দাঁতব্যথা ও ক্লান্তিসহ জ্বরে।"
            )
            g.contains("paracetamol") -> listOf(
                "জ্বর কমানোর জন্য (ভাইরাল জ্বর, সর্দি-ফ্লু বা টিকার পর)।",
                "মাথাব্যথা, শরীর ব্যথা, দাঁতব্যথা ও হালকা-মাঝারি ব্যথা উপশমে।",
                "যাদের NSAID ব্যথানাশক নিষেধ তাদের জন্য নিরাপদ বিকল্প।"
            )
            g.contains("omeprazole") || g.contains("esomeprazole") || g.contains("pantoprazole") -> listOf(
                "গ্যাস্ট্রিক, অ্যাসিডিটি, বুক জ্বালাপোড়া (GERD) নিয়ন্ত্রণে।",
                "পাকস্থলী ও ডিওডেনাল আলসার চিকিৎসা ও প্রতিরোধে।",
                "ব্যথানাশক ওষুধের পাশে পাকস্থলী সুরক্ষায়।"
            )
            g.contains("fexofenadine") -> listOf(
                "হাঁচি, নাক চুলকানি ও অ্যালার্জিক রাইনাইটিস উপশমে।",
                "ঘুমঘুম ভাব কম হওয়ায় দিনের বেলায় ব্যবহারের উপযোগী।"
            )
            g.contains("cetirizine") -> listOf(
                "অ্যালার্জিক সর্দি, হাঁচি ও চোখ দিয়ে পানি পড়া কমাতে।",
                "ত্বকের অ্যালার্জি, চুলকানি ও আমবাত (আর্টিকারিয়া) উপশমে।"
            )
            g.contains("azithromycin") || g.contains("cefixime") || g.contains("ciprofloxacin") || g.contains("amoxicillin") -> listOf(
                "চিকিৎসকের পরামর্শে ব্যাকটেরিয়াজনিত সংক্রমণ (শ্বাসনালী, কান, গলা, মূত্রনালী ইত্যাদি) চিকিৎসায়।",
                "সাধারণ ভাইরাল সর্দি-কাশিতে কার্যকর নয়।"
            )
            g.contains("metronidazole") -> listOf(
                "আমাশয়, ডায়রিয়া ও অ্যানঅ্যারোবিক ব্যাকটেরিয়া/প্রোটোজোয়া সংক্রমণে।",
                "দাঁতের মাড়ির সংক্রমণে চিকিৎসকের পরামর্শে।"
            )
            g.contains("domperidone") -> listOf(
                "বমি ও বমিভাব কমাতে।",
                "পেট ফাঁপা, বদহজম ও খাবার হজম না হওয়ার অস্বস্তিতে।"
            )
            g.contains("losartan") || g.contains("amlodipine") -> listOf(
                "উচ্চ রক্তচাপ (হাইপারটেনশন) নিয়ন্ত্রণে রেখে স্ট্রোক ও হৃদরোগের ঝুঁকি কমাতে।",
                "চিকিৎসকের নির্দেশে নিয়মিত সেবনযোগ্য।"
            )
            g.contains("metformin") -> listOf(
                "টাইপ-২ ডায়াবেটিসে রক্তের শর্করা নিয়ন্ত্রণের প্রাথমিক ওষুধ।",
                "চিকিৎসকের পরামর্শে ইনসুলিন রেজিস্ট্যান্স বা PCOS-এ ব্যবহৃত।"
            )
            g.contains("atorvastatin") -> listOf(
                "রক্তে ক্ষতিকর কোলেস্টেরল (LDL) ও ট্রাইগ্লিসারাইড কমাতে।",
                "হার্ট অ্যাটাক ও স্ট্রোকের ঝুঁকি কমাতে।"
            )
            g.contains("aceclofenac") || g.contains("naproxen") -> listOf(
                "হাঁটু-কোমর ব্যথা, বাত ও জয়েন্টের প্রদাহ উপশমে।",
                "দাঁতব্যথা, মাংসপেশির টান ও স্বল্পমেয়াদি ব্যথা কমাতে।"
            )
            g.contains("salbutamol") -> listOf(
                "হঠাৎ শ্বাসকষ্ট, হাঁপানি বা হুইজিংয়ের দ্রুত উপশমে (রেসকিউ ইনহেলার)।",
                "ব্যায়ামের আগে শ্বাসকষ্ট প্রতিরোধে।"
            )
            g.contains("rehydration") -> listOf(
                "ডায়রিয়া, বমি বা অতিরিক্ত ঘামের পানিশূন্যতা প্রতিরোধ ও চিকিৎসায়।",
                "শরীরের প্রয়োজনীয় লবণ ও পানি পূরণ করে।"
            )
            else -> detail.uses
        }
    }

    fun localizeAdultDose(detail: MedicineDetailPayload, language: AppLanguage): DosageSection {
        val dose = detail.adultDose
        if (language != AppLanguage.BN) return dose
        if (dose.summary.any { it in '\u0980'..'\u09FF' }) return dose
        if (!dose.isAvailable) {
            return dose.copy(
                summary = "প্রাপ্তবয়স্কদের জন্য উপযোগী নয় / চিকিৎসকের পরামর্শে উপযুক্ত মাত্রা নির্বাচন করুন।",
                timing = null,
            )
        }
        return dose.copy(
            timing = when {
                dose.timing?.contains("evening", true) == true -> "সন্ধ্যা বা রাতে খাবারের সাথে বা ছাড়া।"
                dose.timing?.contains("before breakfast", true) == true || dose.timing?.contains("before a meal", true) == true -> "খাবারের ৩০–৬০ মিনিট আগে, পুরোটি গিলে খান।"
                dose.timing?.contains("after food", true) == true || dose.timing?.contains("after meals", true) == true -> "ভরা পেটে (খাবারের পর) পর্যাপ্ত পানিসহ খান।"
                dose.timing?.contains("bedtime", true) == true -> "ঘুমানোর আগে গ্রহণ করুন।"
                else -> dose.timing
            },
            note = if (detail.therapeuticClass.lowercase().contains("antibiotic")) {
                "প্রেসক্রিপশন ছাড়া দেবেন না (Rx)। সম্পূর্ণ কোর্স শেষ করুন।"
            } else {
                dose.note
            },
        )
    }

    fun localizeChildDose(detail: MedicineDetailPayload, language: AppLanguage): DosageSection {
        val dose = detail.childDose
        if (language != AppLanguage.BN) return dose
        if (dose.summary.any { it in '\u0980'..'\u09FF' }) return dose
        if (!dose.isAvailable) {
            return dose.copy(
                summary = "সুপারিশ করা হয় না / শিশুদের ডোজের জন্য চিকিৎসকের পরামর্শ নিন।",
                timing = null,
                note = "প্রেসক্রিপশন ছাড়া শিশুদের দেবেন না।",
            )
        }
        return dose
    }
}
