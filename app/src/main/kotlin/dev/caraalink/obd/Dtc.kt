package dev.caraalink.obd

/**
 * Engine trouble codes (the check-engine light): reading them from Mode 03
 * replies and saying what they mean in Arabic. Pure, so it is unit-tested.
 */
object Dtc {
    /** From a "0101" reply: whether the check-engine light is on, and how many codes are stored. */
    fun milStatus(resp: String): Pair<Boolean, Int>? {
        val a = Elm327.mode01(resp, 0x01)?.getOrNull(0) ?: return null
        return ((a and 0x80) != 0) to (a and 0x7F)
    }

    /** The codes in a Mode 03 reply ("P0301", ...), in order and without repeats. */
    fun parse(resp: String): List<String> {
        if (Elm327.isError(resp)) return emptyList()
        val lines = resp.split('\n').map { it.replace(" ", "").trim() }.filter { it.isNotEmpty() }
        val multiFrame = lines.any { Regex("^[0-9A-F]:").containsMatchIn(it) }
        val payloads: List<String> = if (multiFrame) {
            // CAN, several frames: "00E", "0:4304...", "1:...". Join the frames into one message.
            listOf(lines.filter { it.contains(':') }.joinToString("") { it.substringAfter(':') })
        } else lines
        val out = LinkedHashSet<String>()
        for (p in payloads) {
            val i = p.indexOf("43")
            if (i < 0) continue
            var data = p.substring(i + 2)
            if (data.length % 2 != 0) data = data.dropLast(1)
            // On CAN the first byte is how many codes follow (an odd number of bytes, or several frames,
            // which can end in padding); older protocols send three codes per line with no count.
            var n = data.length / 4
            if (multiFrame || (data.length / 2) % 2 == 1) {
                n = minOf(data.substring(0, 2).toIntOrNull(16) ?: 0, (data.length - 2) / 4)
                data = data.substring(2)
            }
            for (k in 0 until n) {
                val b1 = data.substring(k * 4, k * 4 + 2).toIntOrNull(16) ?: continue
                val b2 = data.substring(k * 4 + 2, k * 4 + 4).toIntOrNull(16) ?: continue
                if (b1 == 0 && b2 == 0) continue
                out += code(b1, b2)
            }
        }
        return out.toList()
    }

    fun code(b1: Int, b2: Int): String {
        val letter = "PCBU"[b1 shr 6]
        return "$letter${(b1 shr 4) and 3}${"%X".format(b1 and 0xF)}${"%02X".format(b2)}"
    }

    /** What the code means, in Arabic: the exact code when known, otherwise its group. */
    fun meaning(code: String): String {
        KNOWN[code]?.let { return it }
        if (code.length != 5) return "كود عطل"
        val system = when (code[0]) {
            'P' -> "المكنة والفتيس"
            'C' -> "الشاسيه (الفرامل أو الدركسيون)"
            'B' -> "جسم العربية (الإيرباج أو التكييف أو الكهربا)"
            else -> "شبكة الكمبيوترات في العربية"
        }
        if (code[0] != 'P') return "عطل في $system"
        return when (code[2]) {
            '0', '1', '2' -> "مشكلة في خليط الهوا والبنزين أو حساساته"
            '3' -> "مشكلة في الإشعال أو تقطيع في المكنة"
            '4' -> "مشكلة في نظام العادم والانبعاثات"
            '5' -> "مشكلة في السرعة أو السلانسيه أو الكهربا"
            '6' -> "مشكلة في كمبيوتر المكنة أو أسلاكه"
            '7', '8', '9' -> "مشكلة في الفتيس"
            else -> "عطل في $system"
        }
    }

    private val KNOWN = mapOf(
        "P0100" to "حساس الهوا (MAF) فيه مشكلة",
        "P0101" to "قراية حساس الهوا (MAF) مش منطقية",
        "P0102" to "حساس الهوا (MAF) قرايته واطية",
        "P0103" to "حساس الهوا (MAF) قرايته عالية",
        "P0105" to "حساس ضغط المانيفولد (MAP) فيه مشكلة",
        "P0106" to "قراية حساس ضغط المانيفولد (MAP) مش منطقية",
        "P0107" to "حساس ضغط المانيفولد (MAP) قرايته واطية",
        "P0108" to "حساس ضغط المانيفولد (MAP) قرايته عالية",
        "P0110" to "حساس حرارة الهوا الداخل فيه مشكلة",
        "P0112" to "حساس حرارة الهوا الداخل قرايته واطية",
        "P0113" to "حساس حرارة الهوا الداخل قرايته عالية",
        "P0115" to "حساس حرارة المية فيه مشكلة",
        "P0117" to "حساس حرارة المية قرايته واطية",
        "P0118" to "حساس حرارة المية قرايته عالية",
        "P0120" to "حساس البدال (الثروتل) فيه مشكلة",
        "P0121" to "قراية حساس البدال (الثروتل) مش منطقية",
        "P0122" to "حساس البدال (الثروتل) قرايته واطية",
        "P0123" to "حساس البدال (الثروتل) قرايته عالية",
        "P0125" to "المكنة بتاخد وقت طويل عشان تسخن",
        "P0128" to "البلف الحراري (الثرموستات) غالباً مفتوح على طول",
        "P0130" to "حساس الأكسجين الأول فيه مشكلة",
        "P0131" to "حساس الأكسجين الأول قرايته واطية",
        "P0132" to "حساس الأكسجين الأول قرايته عالية",
        "P0133" to "حساس الأكسجين الأول بطيء",
        "P0134" to "حساس الأكسجين الأول مش بيدي قراية",
        "P0135" to "سخان حساس الأكسجين الأول فيه مشكلة",
        "P0136" to "حساس الأكسجين التاني فيه مشكلة",
        "P0137" to "حساس الأكسجين التاني قرايته واطية",
        "P0138" to "حساس الأكسجين التاني قرايته عالية",
        "P0141" to "سخان حساس الأكسجين التاني فيه مشكلة",
        "P0171" to "الخليط فقير (هوا كتير أو بنزين قليل)، غالباً تهريب هوا أو طرمبة بنزين أو بخاخات",
        "P0172" to "الخليط غني (بنزين كتير)، غالباً بخاخات أو حساس الهوا",
        "P0201" to "بخاخ السلندر الأول فيه مشكلة",
        "P0202" to "بخاخ السلندر التاني فيه مشكلة",
        "P0203" to "بخاخ السلندر التالت فيه مشكلة",
        "P0204" to "بخاخ السلندر الرابع فيه مشكلة",
        "P0230" to "دايرة طرمبة البنزين فيها مشكلة",
        "P0300" to "تقطيع في المكنة (ميس فاير) في أكتر من سلندر",
        "P0301" to "تقطيع (ميس فاير) في السلندر الأول",
        "P0302" to "تقطيع (ميس فاير) في السلندر التاني",
        "P0303" to "تقطيع (ميس فاير) في السلندر التالت",
        "P0304" to "تقطيع (ميس فاير) في السلندر الرابع",
        "P0325" to "حساس الصفعة (النوك) فيه مشكلة",
        "P0327" to "حساس الصفعة (النوك) قرايته واطية",
        "P0335" to "حساس الكرنك فيه مشكلة",
        "P0340" to "حساس الكامة فيه مشكلة",
        "P0351" to "موبينة السلندر الأول فيها مشكلة",
        "P0352" to "موبينة السلندر التاني فيها مشكلة",
        "P0353" to "موبينة السلندر التالت فيها مشكلة",
        "P0354" to "موبينة السلندر الرابع فيها مشكلة",
        "P0400" to "نظام EGR فيه مشكلة",
        "P0401" to "نظام EGR مش بيعدّي كفاية",
        "P0420" to "كفاءة الشكمان الحفّاز (الكتالايزر) واطية",
        "P0421" to "الشكمان الحفّاز (الكتالايزر) مش بيسخن كفاية",
        "P0440" to "نظام أبخرة البنزين فيه مشكلة",
        "P0441" to "نظام أبخرة البنزين: التدفق مش مظبوط",
        "P0442" to "تهريب صغير في نظام أبخرة البنزين (غالباً غطا التانك)",
        "P0443" to "بلف تنقية أبخرة البنزين فيه مشكلة",
        "P0446" to "بلف تهوية أبخرة البنزين فيه مشكلة",
        "P0455" to "تهريب كبير في نظام أبخرة البنزين (غطا التانك مش مقفول؟)",
        "P0456" to "تهريب صغير جداً في نظام أبخرة البنزين",
        "P0500" to "حساس سرعة العربية فيه مشكلة",
        "P0505" to "التحكم في السلانسيه فيه مشكلة",
        "P0506" to "السلانسيه أوطى من المفروض",
        "P0507" to "السلانسيه أعلى من المفروض",
        "P0560" to "فولت الكهربا في العربية مش طبيعي",
        "P0562" to "فولت الكهربا واطي (بطارية أو دينامو)",
        "P0563" to "فولت الكهربا عالي",
        "P0600" to "مشكلة في الاتصال بكمبيوتر المكنة",
        "P0605" to "ذاكرة كمبيوتر المكنة فيها مشكلة",
        "P0700" to "كمبيوتر الفتيس مسجّل عطل",
        "P0705" to "حساس وضع الفتيس فيه مشكلة",
        "P0715" to "حساس سرعة دخول الفتيس فيه مشكلة",
        "P0720" to "حساس سرعة خروج الفتيس فيه مشكلة",
        "P0730" to "نسبة الترس في الفتيس مش مظبوطة",
    )
}
