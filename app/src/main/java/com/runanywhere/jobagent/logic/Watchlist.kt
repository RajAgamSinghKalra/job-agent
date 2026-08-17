package com.runanywhere.jobagent.logic

data class AtsBoard(
    val company: String,
    val kind: String,
    val slug: String,
)

object Watchlist {
    val defaultBoards: List<AtsBoard> = listOf(
        AtsBoard("Stripe", "greenhouse", "stripe"),
        AtsBoard("Airbnb", "greenhouse", "airbnb"),
        AtsBoard("Discord", "greenhouse", "discord"),
        AtsBoard("Cloudflare", "greenhouse", "cloudflare"),
        AtsBoard("Databricks", "greenhouse", "databricks"),
        AtsBoard("Figma", "greenhouse", "figma"),
        AtsBoard("Reddit", "greenhouse", "reddit"),
        AtsBoard("CloudKitchens", "greenhouse", "cloudkitchens"),
        AtsBoard("Anduril", "greenhouse", "andurilindustries"),
        AtsBoard("Scale AI", "greenhouse", "scaleai"),
        AtsBoard("Hugging Face", "greenhouse", "huggingface"),
        AtsBoard("Vercel", "greenhouse", "vercel"),
        AtsBoard("Plaid", "greenhouse", "plaid"),
        AtsBoard("Rippling", "greenhouse", "rippling"),
        AtsBoard("Brex", "greenhouse", "brex"),
        AtsBoard("Coinbase", "greenhouse", "coinbase"),
        AtsBoard("Instacart", "greenhouse", "instacart"),
        AtsBoard("Robinhood", "greenhouse", "robinhood"),
        AtsBoard("Affirm", "greenhouse", "affirm"),
        AtsBoard("Flexport", "greenhouse", "flexport"),
        AtsBoard("Palantir", "lever", "palantir"),
        AtsBoard("Netflix", "lever", "netflix"),
        AtsBoard("Twitch", "lever", "twitch"),
        AtsBoard("Atlassian", "lever", "atlassian"),
        AtsBoard("Shopify", "lever", "shopify"),
        AtsBoard("OpenAI", "ashby", "openai"),
        AtsBoard("Anthropic", "ashby", "anthropic"),
        AtsBoard("Ramp", "ashby", "ramp"),
        AtsBoard("Linear", "ashby", "linear"),
        AtsBoard("Notion", "ashby", "notion"),
        AtsBoard("Perplexity", "ashby", "perplexity"),
        AtsBoard("Cursor", "ashby", "cursor"),
        AtsBoard("Anysphere", "ashby", "anysphere"),
        AtsBoard("Runway", "ashby", "runwayml"),
        AtsBoard("Harvey", "ashby", "harvey"),
    )

    fun parseUserSlugs(raw: String): List<AtsBoard> {
        return raw.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { line ->
            val parts = line.split(":", limit = 3).map { it.trim() }
            when (parts.size) {
                2 -> AtsBoard(parts[1], parts[0].lowercase(), parts[1])
                3 -> AtsBoard(parts[2], parts[0].lowercase(), parts[1])
                else -> null
            }
        }.toList()
    }
}
