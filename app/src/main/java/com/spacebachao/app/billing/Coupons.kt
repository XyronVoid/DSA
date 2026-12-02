package com.spacebachao.app.billing

import com.spacebachao.app.data.Tier
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Offline coupon codes (for testers and the owner).
 * Only a slow hash of each code is stored here, so the codes themselves are not in the app or the repo.
 * To add or revoke codes: generate new ones with the private script and ship an update.
 */
object Coupons {
    private const val SALT = "storage-compressor/coupon/v1"
    private const val ROUNDS = 20_000

    /** days = 0 means no end date. */
    class Match(val hash: String, val tier: Tier, val days: Int)

    private class Entry(val hash: String, val tier: Tier, val days: Int)

    private val ENTRIES = listOf(
        Entry("7ef0d5a5bd14c742ac369b7875c71dcb7330304ffcb02986ff2198e7adec4ff4", Tier.PRO_PLUS, 0), // owner, no end date
        Entry("5ada7d41e575e5eb2828a4d37aeb649e1c030bd64959249a255a6d0668836334", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("02d86bdd931e0237b44da5cfc5bf78b2105b0111645e322460b50dc47088c187", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("6379f1f8a2d608325833ac63b6a23aeb71282b3f8ee19657cf43916a5bb64c9c", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("3eb74fa768779ad43d5f0fe6bd0056e9228f0f45010474e8ac45badf340ac91b", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("c12a1921b5e4ace65a32a0c9f784ad909a0bf7e8d36a4cbfbdeb07df87ce09d6", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("30fb5b0df844e35f9f0637d8ce159d7b511103ba515d3d7ee2e91a0fb1264205", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("8ae9eb7cd39c4a72ef8126348848642fb0bc075ce6412195281b2180171c3068", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("c60403cb2717f0fff32429236947fe566460aa1313b808c5d3146cae2623594b", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("4e5c8c7b6ffd7d45a01d4aa38443798a52f2519a1d32ca6130ac3eb67cc1366d", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("4e5e0da78eb7ba81e27119814f93777e107c5850dd075556969dc7277c7238b2", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("278344162a3c7b2ac1ed8b479a4d4016f05f83948349fde7c1a3e370c0856ca5", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("ce1914a140cda62b8686634cdbddfe679c262ff8d29b29de76166dceff6ec3e6", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("b504aec79d4d3f3f34c8d17d843685a4bea8fa58d2947827af0593f2cdfe0d27", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("6106795ef6a94850a049590f0ee40834b01553a6bbc27a35c7ad15bfdef0ee6c", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("2eb4fe7b463116715abc07099e38ed37815e7be574fdeb8ef67e537c792bd25f", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("51c83de4c311733dacc16e2d83bb346af75457c558c3144b3ef59735bd0aa29c", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("8f7a190c1eba7ce07ed2d9f9c33c1a37cb0d9ba0ce39bc2b4c01dac3936289a3", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("624ae676bf21406b7a748e6b8b697bdf974ca031f50f26a1c13d9e198c8b206e", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("170d04d23472394c491a367faa222cb376d420a3be243e84c37d68871132bdb5", Tier.PRO_PLUS, 90), // tester, 90 days
        Entry("fff25cdcaf31fe7a9a2661fb44a7e560aab9d7e2207f56a830c955cc1e021b2a", Tier.PRO_PLUS, 90), // tester, 90 days
    )

    /** Upper case, no spaces or dashes, O→0 and I/L→1 so typing mistakes still work. */
    fun normalize(input: String): String = buildString {
        for (c in input.uppercase()) {
            when {
                c == 'O' -> append('0')
                c == 'I' || c == 'L' -> append('1')
                c.code < 128 && c.isLetterOrDigit() -> append(c)
            }
        }
    }

    private fun hashOf(normalized: String): String {
        val spec = PBEKeySpec(normalized.toCharArray(), SALT.toByteArray(), ROUNDS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** null = not a valid code. Slow on purpose (call off the main thread). */
    fun find(input: String): Match? {
        val code = normalize(input)
        if (code.length < 10) return null
        val hash = runCatching { hashOf(code) }.getOrNull() ?: return null
        val entry = ENTRIES.firstOrNull { it.hash == hash } ?: return null
        return Match(hash, entry.tier, entry.days)
    }
}
