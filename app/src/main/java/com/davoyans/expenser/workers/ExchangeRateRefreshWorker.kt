package com.davoyans.expenser.workers

import android.content.Context
import android.util.Log
import androidx.work.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.data.repository.ExchangeRateRepository
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

class ExchangeRateRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ExchangeRateWorker"
        private const val WORK_NAME = "exchange_rate_daily"
        private const val FRANKFURTER_BASE = "https://api.frankfurter.dev"
        private const val CBA_SOAP_URL = "https://api.cba.am/exchangerates.asmx"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<ExchangeRateRefreshWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun scheduleNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<ExchangeRateRefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as ExpenserApplication
        val rateRepo = app.container.exchangeRateRepo
        val currencyRepo = app.container.currencyRepo

        val provider = rateRepo.getProvider()
        if (provider == ExchangeRateRepository.PROVIDER_NONE || provider == ExchangeRateRepository.PROVIDER_MANUAL) {
            Log.d(TAG, "provider=$provider skipping fetch")
            return Result.success()
        }

        Log.d(TAG, "refresh_started provider=$provider")

        return try {
            val defaultCurrency = currencyRepo.getDefault()?.code ?: "AMD"
            val activeCurrencies = currencyRepo.getActiveOnce().map { it.code }.filter { it != defaultCurrency }

            when (provider) {
                ExchangeRateRepository.PROVIDER_FRANKFURTER -> fetchFrankfurter(rateRepo, defaultCurrency, activeCurrencies)
                ExchangeRateRepository.PROVIDER_ARM_CBA -> fetchCba(rateRepo, defaultCurrency, activeCurrencies)
                else -> {}
            }

            rateRepo.setLastRefreshAt(System.currentTimeMillis())
            rateRepo.setLastError(null)
            Log.d(TAG, "refresh_succeeded provider=$provider")
            Result.success()
        } catch (e: Exception) {
            val msg = "refresh_failed provider=$provider err=${e.message}"
            Log.e(TAG, msg)
            rateRepo.setLastError(e.message)
            Result.retry()
        }
    }

    private suspend fun fetchFrankfurter(rateRepo: ExchangeRateRepository, base: String, quotes: List<String>) {
        if (quotes.isEmpty()) return
        val quotesParam = quotes.joinToString(",")
        val urlStr = "$FRANKFURTER_BASE/v2/rates?base=$base&quotes=$quotesParam"
        Log.d(TAG, "frankfurter_request url=$urlStr")
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        try {
            val code = conn.responseCode
            if (code != 200) throw Exception("HTTP $code from Frankfurter")
            val body = conn.inputStream.bufferedReader().readText()
            // Parse: {"base":"AMD","date":"2026-06-12","rates":{"USD":0.002587,"GEL":0.007042}}
            val ratesObj = body.substringAfter("\"rates\":{").substringBefore("}")
            val rateDate = body.substringAfter("\"date\":\"").substringBefore("\"")
            ratesObj.split(",").forEach { pair ->
                val parts = pair.trim().split(":")
                if (parts.size == 2) {
                    val quote = parts[0].trim().trim('"')
                    val rate = parts[1].trim().toDoubleOrNull() ?: return@forEach
                    rateRepo.upsertAutoRate(base, quote, rate, ExchangeRateRepository.PROVIDER_FRANKFURTER, rateDate)
                    Log.d(TAG, "frankfurter_rate $base->$quote=$rate")
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun fetchCba(rateRepo: ExchangeRateRepository, defaultCurrency: String, activeCurrencies: List<String>) {
        val soapBody = """<?xml version="1.0" encoding="utf-8"?>
<soap:Envelope xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
               xmlns:xsd="http://www.w3.org/2001/XMLSchema"
               xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
  <soap:Body>
    <ExchangeRatesLatest xmlns="http://www.cba.am/" />
  </soap:Body>
</soap:Envelope>""".trimIndent()

        Log.d(TAG, "cba_request url=$CBA_SOAP_URL")
        val conn = URL(CBA_SOAP_URL).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "text/xml; charset=utf-8")
        conn.setRequestProperty("SOAPAction", "http://www.cba.am/ExchangeRatesLatest")
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        try {
            conn.outputStream.write(soapBody.toByteArray(Charsets.UTF_8))
            val code = conn.responseCode
            if (code != 200) throw Exception("HTTP $code from CBA")
            val responseXml = conn.inputStream.bufferedReader().readText()

            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(InputSource(StringReader(responseXml)))
            val rates = doc.getElementsByTagName("ExchangeRate")
            val today = java.time.LocalDate.now().toString()

            for (i in 0 until rates.length) {
                val node = rates.item(i)
                val children = node.childNodes
                var iso = ""; var amount = 1.0; var rate = 0.0
                for (j in 0 until children.length) {
                    when (children.item(j).nodeName) {
                        "ISO" -> iso = children.item(j).textContent.trim()
                        "Amount" -> amount = children.item(j).textContent.trim().toDoubleOrNull() ?: 1.0
                        "Rate" -> rate = children.item(j).textContent.trim().toDoubleOrNull() ?: 0.0
                    }
                }
                if (iso.isBlank() || rate == 0.0) continue
                val oneUnitInAmd = rate / amount

                // Store as: 1 ISO = X AMD (base=iso, quote=AMD)
                rateRepo.upsertAutoRate(iso, "AMD", oneUnitInAmd, ExchangeRateRepository.PROVIDER_ARM_CBA, today)

                // If default currency is not AMD, also store cross rates
                if (defaultCurrency != "AMD" && activeCurrencies.contains(iso)) {
                    val defaultInAmd = rateRepo.getRate(defaultCurrency, "AMD")?.rate
                    if (defaultInAmd != null && defaultInAmd != 0.0) {
                        val rateToDefault = oneUnitInAmd / defaultInAmd
                        rateRepo.upsertAutoRate(iso, defaultCurrency, rateToDefault, ExchangeRateRepository.PROVIDER_ARM_CBA, today)
                    }
                }
                Log.d(TAG, "cba_rate $iso->AMD=$oneUnitInAmd")
            }
        } finally {
            conn.disconnect()
        }
    }
}
