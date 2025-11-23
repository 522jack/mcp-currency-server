package com.claude.mcp.currency

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val logger = KotlinLogging.logger {}

/**
 * Service for getting currency exchange rates based on country code
 */
class CurrencyService(
    private val httpClient: HttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class ExchangeRateResponse(
        val base: String,
        val rates: Map<String, Double>
    )

    /**
     * Get currency exchange rate for a country
     */
    suspend fun getCurrencyByCountry(countryCode: String, targetCurrency: String = "USD"): Result<String> {
        return try {
            logger.info { "Fetching currency information for country: $countryCode" }

            // Step 1: Get currency code from country code
            val currencyCode = getCurrencyCodeByCountry(countryCode)
            if (currencyCode == null) {
                return Result.failure(Exception("Country code not found: $countryCode. Please use ISO 3166-1 alpha-2 country codes (e.g., 'US', 'GB', 'RU')"))
            }

            // Step 2: Get exchange rate
            val exchangeRate = getExchangeRate(currencyCode, targetCurrency).getOrElse {
                return Result.failure(it)
            }

            val formatted = formatCurrencyInfo(countryCode, currencyCode, targetCurrency, exchangeRate)
            logger.info { "Successfully fetched currency info for $countryCode" }
            Result.success(formatted)
        } catch (e: Exception) {
            logger.error(e) { "Error fetching currency for country: $countryCode" }
            Result.failure(e)
        }
    }

    private suspend fun getExchangeRate(baseCurrency: String, targetCurrency: String): Result<Double> {
        return try {
            // Using exchangerate-api.com free tier
            val response = httpClient.get("https://api.exchangerate-api.com/v4/latest/$baseCurrency")

            if (response.status == HttpStatusCode.OK) {
                val rateData = json.decodeFromString<ExchangeRateResponse>(response.bodyAsText())
                val rate = rateData.rates[targetCurrency]
                    ?: return Result.failure(Exception("Target currency not found: $targetCurrency"))
                Result.success(rate)
            } else {
                Result.failure(Exception("Failed to fetch exchange rate: ${response.status}"))
            }
        } catch (e: Exception) {
            logger.error(e) { "Error fetching exchange rate for $baseCurrency to $targetCurrency" }
            Result.failure(e)
        }
    }

    private fun getCurrencyCodeByCountry(countryCode: String): String? {
        return countryToCurrencyMap[countryCode.uppercase()]
    }

    private fun formatCurrencyInfo(
        countryCode: String,
        currencyCode: String,
        targetCurrency: String,
        exchangeRate: Double
    ): String {
        val countryName = countryCodeToName[countryCode.uppercase()] ?: countryCode

        return buildString {
            appendLine("💱 Currency Information")
            appendLine()
            appendLine("🌍 Country: $countryName ($countryCode)")
            appendLine("💵 Currency: ${getCurrencyName(currencyCode)} ($currencyCode)")
            appendLine()
            appendLine("📊 Exchange Rate:")
            appendLine("   1 $currencyCode = ${String.format("%.4f", exchangeRate)} $targetCurrency")
            appendLine("   1 $targetCurrency = ${String.format("%.4f", 1 / exchangeRate)} $currencyCode")
            appendLine()
            appendLine("💡 Example conversions:")
            appendLine("   100 $currencyCode = ${String.format("%.2f", 100 * exchangeRate)} $targetCurrency")
            appendLine("   100 $targetCurrency = ${String.format("%.2f", 100 / exchangeRate)} $currencyCode")
        }
    }

    private fun getCurrencyName(currencyCode: String): String {
        return currencyNames[currencyCode] ?: currencyCode
    }

    companion object {
        // Map of country codes to currency codes
        private val countryToCurrencyMap = mapOf(
            "US" to "USD", "GB" to "GBP", "EU" to "EUR", "JP" to "JPY",
            "CA" to "CAD", "AU" to "AUD", "CH" to "CHF", "CN" to "CNY",
            "RU" to "RUB", "IN" to "INR", "BR" to "BRL", "MX" to "MXN",
            "ZA" to "ZAR", "KR" to "KRW", "SG" to "SGD", "NZ" to "NZD",
            "NO" to "NOK", "SE" to "SEK", "DK" to "DKK", "PL" to "PLN",
            "TR" to "TRY", "AE" to "AED", "SA" to "SAR", "IL" to "ILS",
            "TH" to "THB", "MY" to "MYR", "ID" to "IDR", "PH" to "PHP",
            "VN" to "VND", "EG" to "EGP", "NG" to "NGN", "AR" to "ARS",
            "CL" to "CLP", "CO" to "COP", "PE" to "PEN", "CZ" to "CZK",
            "HU" to "HUF", "RO" to "RON", "UA" to "UAH", "KZ" to "KZT",

            // European countries using EUR
            "DE" to "EUR", "FR" to "EUR", "IT" to "EUR", "ES" to "EUR",
            "NL" to "EUR", "BE" to "EUR", "AT" to "EUR", "PT" to "EUR",
            "GR" to "EUR", "FI" to "EUR", "IE" to "EUR", "SK" to "EUR",
            "SI" to "EUR", "LT" to "EUR", "LV" to "EUR", "EE" to "EUR",
            "CY" to "EUR", "MT" to "EUR", "LU" to "EUR",

            // Additional countries
            "HK" to "HKD", "TW" to "TWD", "BD" to "BDT", "PK" to "PKR",
            "BG" to "BGN", "HR" to "HRK", "RS" to "RSD", "BA" to "BAM"
        )

        private val countryCodeToName = mapOf(
            "US" to "United States", "GB" to "United Kingdom", "EU" to "European Union",
            "JP" to "Japan", "CA" to "Canada", "AU" to "Australia", "CH" to "Switzerland",
            "CN" to "China", "RU" to "Russia", "IN" to "India", "BR" to "Brazil",
            "MX" to "Mexico", "ZA" to "South Africa", "KR" to "South Korea",
            "SG" to "Singapore", "NZ" to "New Zealand", "NO" to "Norway", "SE" to "Sweden",
            "DK" to "Denmark", "PL" to "Poland", "TR" to "Turkey", "AE" to "UAE",
            "SA" to "Saudi Arabia", "IL" to "Israel", "TH" to "Thailand",
            "MY" to "Malaysia", "ID" to "Indonesia", "PH" to "Philippines",
            "VN" to "Vietnam", "EG" to "Egypt", "NG" to "Nigeria", "AR" to "Argentina",
            "CL" to "Chile", "CO" to "Colombia", "PE" to "Peru", "CZ" to "Czech Republic",
            "HU" to "Hungary", "RO" to "Romania", "UA" to "Ukraine", "KZ" to "Kazakhstan",
            "DE" to "Germany", "FR" to "France", "IT" to "Italy", "ES" to "Spain",
            "NL" to "Netherlands", "BE" to "Belgium", "AT" to "Austria", "PT" to "Portugal",
            "GR" to "Greece", "FI" to "Finland", "IE" to "Ireland", "SK" to "Slovakia",
            "HK" to "Hong Kong", "TW" to "Taiwan", "BD" to "Bangladesh", "PK" to "Pakistan"
        )

        private val currencyNames = mapOf(
            "USD" to "US Dollar", "EUR" to "Euro", "GBP" to "British Pound",
            "JPY" to "Japanese Yen", "CAD" to "Canadian Dollar", "AUD" to "Australian Dollar",
            "CHF" to "Swiss Franc", "CNY" to "Chinese Yuan", "RUB" to "Russian Ruble",
            "INR" to "Indian Rupee", "BRL" to "Brazilian Real", "MXN" to "Mexican Peso",
            "ZAR" to "South African Rand", "KRW" to "South Korean Won", "SGD" to "Singapore Dollar",
            "NZD" to "New Zealand Dollar", "NOK" to "Norwegian Krone", "SEK" to "Swedish Krona",
            "DKK" to "Danish Krone", "PLN" to "Polish Zloty", "TRY" to "Turkish Lira",
            "AED" to "UAE Dirham", "SAR" to "Saudi Riyal", "ILS" to "Israeli Shekel",
            "THB" to "Thai Baht", "MYR" to "Malaysian Ringgit", "IDR" to "Indonesian Rupiah",
            "PHP" to "Philippine Peso", "VND" to "Vietnamese Dong", "EGP" to "Egyptian Pound",
            "HKD" to "Hong Kong Dollar", "TWD" to "Taiwan Dollar"
        )
    }
}