package com.hisaabkitaab.app.core.banks

import androidx.annotation.DrawableRes
import com.hisaabkitaab.app.R

data class NepalBankGroup(
    val category: String,
    val banks: List<String>,
)

/**
 * Complete Nepal Rastra Bank (NRB) licensed banks & financial institutions:
 * Class A Commercial Banks, Class B Development Banks, Class C Finance Companies,
 * and Infrastructure Development Bank — paired with compressed transparent logo headers.
 */
object NepalBanks {
    val groups: List<NepalBankGroup> = listOf(
        NepalBankGroup(
            category = "Commercial Banks (Class A)",
            banks = listOf(
                "Agriculture Development Bank Limited",
                "Citizens Bank International Limited",
                "Everest Bank Limited",
                "Global IME Bank Limited",
                "Himalayan Bank Limited",
                "Kumari Bank Limited",
                "Laxmi Sunrise Bank Limited",
                "Machhapuchchhre Bank Limited",
                "Nabil Bank Limited",
                "Nepal Bank Limited",
                "Nepal Investment Mega Bank Limited",
                "Nepal SBI Bank Limited",
                "NIC Asia Bank Limited",
                "NMB Bank Limited",
                "Prabhu Bank Limited",
                "Prime Commercial Bank Limited",
                "Rastriya Banijya Bank Limited",
                "Sanima Bank Limited",
                "Siddhartha Bank Limited",
                "Standard Chartered Bank Nepal Limited",
            ),
        ),
        NepalBankGroup(
            category = "Development Banks (Class B)",
            banks = listOf(
                "Corporate Development Bank Limited",
                "Excel Development Bank Limited",
                "Garima Bikas Bank Limited",
                "Green Development Bank Limited",
                "Jyoti Bikas Bank Limited",
                "Kamana Sewa Bikas Bank Limited",
                "Karnali Development Bank Limited",
                "Lumbini Bikas Bank Limited",
                "Mahalaxmi Bikas Bank Limited",
                "Miteri Development Bank Limited",
                "Muktinath Bikas Bank Limited",
                "Narayani Development Bank Limited",
                "Salapa Bikash Bank Limited",
                "Saptakoshi Development Bank Limited",
                "Shangri-la Development Bank Limited",
                "Shine Resunga Development Bank Limited",
                "Sindhu Bikas Bank Limited",
            ),
        ),
        NepalBankGroup(
            category = "Finance Companies (Class C)",
            banks = listOf(
                "Best Finance Company Limited",
                "Capital Merchant Banking & Finance Limited",
                "Central Finance Limited",
                "Goodwill Finance Limited",
                "Guheshwori Merchant Banking & Finance Limited",
                "Gurkhas Finance Limited",
                "ICFC Finance Limited",
                "Janaki Finance Company Limited",
                "Manjushree Finance Limited",
                "Multipurpose Finance Company Limited",
                "Nepal Finance Limited",
                "Nepal Share Markets and Finance Limited",
                "Pokhara Finance Limited",
                "Progressive Finance Limited",
                "Reliance Finance Limited",
                "Samriddhi Finance Company Limited",
                "Shree Investment & Finance Company Limited",
            ),
        ),
        NepalBankGroup(
            category = "Infrastructure Development Bank",
            banks = listOf(
                "Nepal Infrastructure Bank Limited (NIFRA)",
            ),
        ),
    )

    val allBanks: List<String> = groups.flatMap { it.banks }

    private val logoResMap: Map<String, Int> = mapOf(
        // Class A
        "Agriculture Development Bank Limited" to R.drawable.ic_bank_agriculture_development_bank,
        "Citizens Bank International Limited" to R.drawable.ic_bank_citizens_bank_international,
        "Everest Bank Limited" to R.drawable.ic_bank_everest_bank,
        "Global IME Bank Limited" to R.drawable.ic_bank_global_ime_bank,
        "Himalayan Bank Limited" to R.drawable.ic_bank_himalayan_bank,
        "Kumari Bank Limited" to R.drawable.ic_bank_kumari_bank,
        "Laxmi Sunrise Bank Limited" to R.drawable.ic_bank_laxmi_sunrise_bank,
        "Machhapuchchhre Bank Limited" to R.drawable.ic_bank_machhapuchchhre_bank,
        "Nabil Bank Limited" to R.drawable.ic_bank_nabil_bank,
        "Nepal Bank Limited" to R.drawable.ic_bank_nepal_bank,
        "Nepal Investment Mega Bank Limited" to R.drawable.ic_bank_nepal_investment_mega_bank,
        "Nepal SBI Bank Limited" to R.drawable.ic_bank_nepal_sbi_bank,
        "NIC Asia Bank Limited" to R.drawable.ic_bank_nic_asia_bank,
        "NMB Bank Limited" to R.drawable.ic_bank_nmb_bank,
        "Prabhu Bank Limited" to R.drawable.ic_bank_prabhu_bank,
        "Prime Commercial Bank Limited" to R.drawable.ic_bank_prime_commercial_bank,
        "Rastriya Banijya Bank Limited" to R.drawable.ic_bank_rastriya_banijya_bank,
        "Sanima Bank Limited" to R.drawable.ic_bank_sanima_bank,
        "Siddhartha Bank Limited" to R.drawable.ic_bank_siddhartha_bank,
        "Standard Chartered Bank Nepal Limited" to R.drawable.ic_bank_standard_chartered_bank_nepal,
        // Class B
        "Corporate Development Bank Limited" to R.drawable.ic_bank_corporate_development_bank,
        "Excel Development Bank Limited" to R.drawable.ic_bank_excel_development_bank,
        "Garima Bikas Bank Limited" to R.drawable.ic_bank_garima_bikas_bank,
        "Green Development Bank Limited" to R.drawable.ic_bank_green_development_bank,
        "Jyoti Bikas Bank Limited" to R.drawable.ic_bank_jyoti_bikas_bank,
        "Kamana Sewa Bikas Bank Limited" to R.drawable.ic_bank_kamana_sewa_bikas_bank,
        "Karnali Development Bank Limited" to R.drawable.ic_bank_karnali_development_bank,
        "Lumbini Bikas Bank Limited" to R.drawable.ic_bank_lumbini_bikas_bank,
        "Mahalaxmi Bikas Bank Limited" to R.drawable.ic_bank_mahalaxmi_bikas_bank,
        "Miteri Development Bank Limited" to R.drawable.ic_bank_miteri_development_bank,
        "Muktinath Bikas Bank Limited" to R.drawable.ic_bank_muktinath_bikas_bank,
        "Narayani Development Bank Limited" to R.drawable.ic_bank_narayani_development_bank,
        "Salapa Bikash Bank Limited" to R.drawable.ic_bank_salapa_bikash_bank,
        "Saptakoshi Development Bank Limited" to R.drawable.ic_bank_saptakoshi_development_bank,
        "Shangri-la Development Bank Limited" to R.drawable.ic_bank_shangri_la_development_bank,
        "Shine Resunga Development Bank Limited" to R.drawable.ic_bank_shine_resunga_development_bank,
        "Sindhu Bikas Bank Limited" to R.drawable.ic_bank_sindhu_bikas_bank,
        // Class C
        "Best Finance Company Limited" to R.drawable.ic_bank_best_finance_company,
        "Capital Merchant Banking & Finance Limited" to R.drawable.ic_bank_capital_merchant_banking_finance,
        "Central Finance Limited" to R.drawable.ic_bank_central_finance,
        "Goodwill Finance Limited" to R.drawable.ic_bank_goodwill_finance,
        "Guheshwori Merchant Banking & Finance Limited" to R.drawable.ic_bank_guheshwori_merchant_banking_finance,
        "Gurkhas Finance Limited" to R.drawable.ic_bank_gurkhas_finance,
        "ICFC Finance Limited" to R.drawable.ic_bank_icfc_finance,
        "Janaki Finance Company Limited" to R.drawable.ic_bank_janaki_finance_company,
        "Manjushree Finance Limited" to R.drawable.ic_bank_manjushree_finance,
        "Multipurpose Finance Company Limited" to R.drawable.ic_bank_multipurpose_finance_company,
        "Nepal Finance Limited" to R.drawable.ic_bank_nepal_finance,
        "Nepal Share Markets and Finance Limited" to R.drawable.ic_bank_nepal_share_markets_and_finance,
        "Pokhara Finance Limited" to R.drawable.ic_bank_pokhara_finance,
        "Progressive Finance Limited" to R.drawable.ic_bank_progressive_finance,
        "Reliance Finance Limited" to R.drawable.ic_bank_reliance_finance,
        "Samriddhi Finance Company Limited" to R.drawable.ic_bank_samriddhi_finance_company,
        "Shree Investment & Finance Company Limited" to R.drawable.ic_bank_shree_investment_and_finance_company,
        // Infrastructure
        "Nepal Infrastructure Bank Limited (NIFRA)" to R.drawable.ic_bank_nepal_infrastructure_bank,
    )

    private val lowerLogoResMap: Map<String, Int> = logoResMap.entries.associate { (k, v) ->
        k.lowercase() to v
    }

    @DrawableRes
    fun logoResForBank(bankName: String?): Int? {
        val trimmed = bankName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return logoResMap[trimmed] ?: lowerLogoResMap[trimmed.lowercase()]
    }
}
