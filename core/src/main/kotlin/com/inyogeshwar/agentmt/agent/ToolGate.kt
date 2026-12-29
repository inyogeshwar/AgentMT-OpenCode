package com.inyogeshwar.agentmt.agent

/**
 * Decides which tools the model sees on a turn. Pure Kotlin (no Android types) so the desktop build can share it.
 *
 * Heavy tools (the browser, remote machines, image generation, GitHub CLI setup) are only offered when the user's
 * recent messages ask for that kind of work, or when the agent already used them in this conversation, so a plain
 * "kaise ho" never opens the browser. Greetings and thanks get no tools at all, which also makes the reply faster
 * (much smaller request).
 */
object ToolGate {
    val BROWSER = setOf("browser", "browser_read", "install_browser_extension")
    /** Installed-extension tools (`ext__<extension>__<tool>`) ride with the browser: they drive WebViews too. */
    const val EXTENSION_PREFIX = "ext__"
    val REMOTE_PREFIXES = listOf("vps", "instabox_")
    val IMAGE = setOf("generate_image")
    val GITHUB = setOf("github_auth")
    /** Optional reverse-engineering CLIs (REA, Craft Anything): offered only when the chat asks for that work. */
    val REVERSE_ENG = setOf("rea_exec", "rea_info", "craft_exec", "craft_info")

    private val SMALL_TALK = setOf(
        "hi", "hii", "hiii", "hiiii", "hello", "helo", "hey", "heya", "yo", "namaste", "namaskar", "salaam", "hola",
        "kaise", "kaisa", "kaisi", "ho", "hai", "hain", "h", "kya", "haal", "hal", "chal", "chaal", "sab", "theek", "thik", "badhiya", "mast",
        "how", "are", "you", "u", "r", "doing", "whats", "what's", "what", "up", "sup", "good", "morning", "evening", "night", "afternoon",
        "thanks", "thank", "thx", "ty", "shukriya", "dhanyavad", "dhanyawad", "bye", "gn", "gm", "bro", "bhai", "bri", "yaar", "sir",
        "dear", "agentmt", "there", "all", "fine", "and", "tum", "aap", "tu", "very", "much", "so", "a", "lot",
    )

    private val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}\\p{M}']+")
    private const val NB = "(?<![\\p{L}\\p{N}\\p{M}])"
    private const val NA = "(?![\\p{L}\\p{N}\\p{M}])"

    private val BROWSER_INTENT = Regex(
        "\\b(browser|website|websites|web ?site|web ?page|webpage|site|chrome|captcha|google|youtube|instagram|facebook|twitter|linkedin|" +
            "amazon|flipkart|gmail|whatsapp web|browse|browsing)\\b|https?://|www\\.|" +
            "\\b[a-z0-9-]+\\.(com|in|org|net|io|dev|app|co|ai|me)\\b|\\b(log ?in|sign ?in|sign ?up)\\b.{0,30}\\b(account|site|on)\\b|" +
            "${NB}(वेबसाइट|वेब ?पेज|ब्राउ[ज़ज]र|ब्राउ[ज़ज]|साइट|क्रोम|कैप्चा|गूगल|यूट्यूब|इंस्टाग्राम|फेसबुक|ट्विटर|लिंक्डइन|अमे[ज़ज][नॉ]न?|फ्लिपकार्ट|जीमेल|व्हाट्स[एऐ]प वेब|लॉग ?इन|लॉगिन|साइन ?इन|साइन ?अप)${NA}",
        RegexOption.IGNORE_CASE,
    )
    private val REMOTE_INTENT = Regex(
        "\\b(vps|ssh|sftp|server|servers|instabox|droplet|ec2|deploy|remote)\\b|" +
            "${NB}(सर्वर|वीपीएस|एसएसएच|इंस्टाबॉक्स|रिमोट|डिप्लॉय)${NA}",
        RegexOption.IGNORE_CASE,
    )
    private val IMAGE_INTENT = Regex(
        "\\b(image|images|picture|photo|logo|icon|illustration|draw|wallpaper|banner|poster|thumbnail|tasveer|tasvir|taswir|chitra|aikon|nano banana)\\b|" +
            "${NB}(तस्वीर|फ़ोटो|फोटो|चित्र|इमेज|लोगो|आइक[नॉ]|आइकन|वॉलपेपर|बैनर|पोस्टर|थंबनेल|नैनो बनाना)${NA}",
        RegexOption.IGNORE_CASE,
    )
    private val GITHUB_INTENT = Regex(
        "\\b(github|githab|gh|repo|repository|pull request|pr|issue|issues)\\b|" +
            "${NB}(गिटहब|रिपॉ[ज़ज]िटरी|रिपो|रेपो|पुल रिक्वेस्ट|इश्यू)${NA}",
        RegexOption.IGNORE_CASE,
    )
    private val PHONE_INTENT = Regex(
        "\\b(phone|android|notification|notify|clipboard|share|toast|apk|apks|xapk|tbk|install|open in app)\\b|" +
            "${NB}(फ़ोन|फोन|मोबाइल|एंड्रॉइड|एंड्रॉयड|नोटिफ़िकेशन|नोटिफिकेशन|क्लिपबोर्ड|शेयर|टोस्ट|एपीके|इंस्टॉल|ऐप इंस्टॉल)${NA}",
        RegexOption.IGNORE_CASE,
    )
    private val REVERSE_INTENT = Regex(
        "\\b(apktool|jadx|baksmali|smali|frida|ghidra|ida\\s*pro|dex2jar|reverse[\\s-]*engineer(?:ing)?|decompile\\s+(?:(?:this|the|an?)\\s+)?apk|" +
            "craft\\s+anything|rea_exec|rea_info|craft_exec|craft_info|\\brea\\b)\\b|" +
            "${NB}(डीकंपाइल|डिकंपाइल|रिवर्स[\\s-]*इंजीनियरिंग?|एपीकेटूल|जाडएक्स|फ्रीडा|गिड्रा|क्राफ्ट एनीथिंग)${NA}",
        RegexOption.IGNORE_CASE,
    )

    /** A short greeting or thanks with nothing to do: answer in text only. */
    fun isSmallTalk(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 60 || t.contains('\n') || t.contains('/') || t.contains('`')) return false
        val words = t.lowercase().replace(WORD_SEPARATOR, " ").split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 8) return false
        return words.all { it in SMALL_TALK }
    }

    fun wantsBrowser(text: String) = BROWSER_INTENT.containsMatchIn(text)
    fun wantsPhone(text: String) = PHONE_INTENT.containsMatchIn(text)

    /**
     * @param names every tool name available this turn
     * @param recentUserText the latest user message(s) of the conversation
     * @param usedTools tool names the agent already called in this conversation (recent rows)
     * @param browserAlways the user turned on "browser always available"
     * @return the names to offer the model
     */
    fun select(names: List<String>, recentUserText: String, usedTools: Set<String>, browserAlways: Boolean): List<String> {
        val browser = browserAlways || wantsBrowser(recentUserText) || usedTools.any { it in BROWSER || it.startsWith(EXTENSION_PREFIX) }
        val remote = REMOTE_INTENT.containsMatchIn(recentUserText) || usedTools.any { u -> REMOTE_PREFIXES.any { u.startsWith(it) } }
        val image = IMAGE_INTENT.containsMatchIn(recentUserText) || usedTools.any { it in IMAGE }
        val github = GITHUB_INTENT.containsMatchIn(recentUserText) || usedTools.any { it in GITHUB }
        val reverseEng = REVERSE_INTENT.containsMatchIn(recentUserText) || usedTools.any { it in REVERSE_ENG }
        return names.filter { n ->
            when {
                n in BROWSER || n.startsWith(EXTENSION_PREFIX) -> browser
                REMOTE_PREFIXES.any { n.startsWith(it) } -> remote
                n in IMAGE -> image
                n in GITHUB -> github
                n in REVERSE_ENG -> reverseEng
                else -> true
            }
        }
    }
}
