package com.instaprep.app.importer

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL

/**
 * Fetches web pages and images for recipe import with server-side-request-forgery (SSRF) protection.
 *
 * Even on a phone this matters: a shared link could point at the home router or another device on the
 * local network. Every hop (including redirects) is checked: http(s) only, ports 80/443, and every
 * resolved address must be public. Sizes, timeouts and content types are capped. No cookies, logins
 * or access-control workarounds: a site that refuses (401/403/429) stops the import.
 *
 * Known limit: the address is checked just before connecting, but HttpURLConnection resolves DNS again,
 * so a host that changes its DNS answer within that window (DNS rebinding) is not fully excluded.
 */
object SafeFetcher {

    enum class Reason { INVALID_URL, BLOCKED_ADDRESS, ACCESS_DENIED, NOT_FOUND, TOO_LARGE, WRONG_TYPE, NETWORK }

    class FetchException(val reason: Reason, message: String) : Exception(message)

    class Response(val finalUrl: String, val contentType: String, val body: ByteArray)

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 InstaPrep/0.2"

    private const val MAX_REDIRECTS = 5

    fun fetch(
        url: String,
        maxBytes: Int,
        accept: String,
        isAllowedType: (String) -> Boolean,
        userAgent: String = USER_AGENT,
    ): Response {
        var current = toUrl(url)
        for (hop in 0..MAX_REDIRECTS) {
            checkAddress(current)
            val conn = (current.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 20_000
                useCaches = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Language", "en-US,en;q=0.8")
            }
            try {
                val code = try {
                    conn.responseCode
                } catch (e: Exception) {
                    throw FetchException(Reason.NETWORK, "Couldn't reach the site.")
                }
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw FetchException(Reason.NETWORK, "The site redirected without a destination.")
                    current = upgrade(URL(current, location))
                    continue
                }
                when (code) {
                    401, 402, 403, 407, 429, 451 -> throw FetchException(Reason.ACCESS_DENIED, "The site refused access.")
                    404, 410 -> throw FetchException(Reason.NOT_FOUND, "That page wasn't found.")
                }
                if (code !in 200..299) throw FetchException(Reason.NETWORK, "The site answered with error $code.")
                val type = (conn.contentType ?: "").lowercase()
                if (!isAllowedType(type)) throw FetchException(Reason.WRONG_TYPE, "That link isn't a web page or image.")
                if (conn.contentLengthLong > maxBytes) throw FetchException(Reason.TOO_LARGE, "The file is too large.")
                val body = conn.inputStream.use { readLimited(it, maxBytes) }
                return Response(current.toString(), type, body)
            } finally {
                conn.disconnect()
            }
        }
        throw FetchException(Reason.NETWORK, "Too many redirects.")
    }

    fun toUrl(text: String): URL {
        val url = try {
            URL(text.trim())
        } catch (e: Exception) {
            throw FetchException(Reason.INVALID_URL, "That doesn't look like a web link.")
        }
        return upgrade(url)
    }

    /** Android blocks plain-http traffic, so http links are tried over https. */
    private fun upgrade(url: URL): URL = when (url.protocol.lowercase()) {
        "https" -> url
        "http" -> URL("https", url.host, if (url.port == 80) -1 else url.port, url.file)
        else -> throw FetchException(Reason.INVALID_URL, "Only web links (https) can be imported.")
    }

    private fun checkAddress(url: URL) {
        if (url.protocol.lowercase() != "https") throw FetchException(Reason.INVALID_URL, "Only web links can be imported.")
        if (url.port != -1 && url.port != 443 && url.port != 80) {
            throw FetchException(Reason.BLOCKED_ADDRESS, "That link uses an unusual port and was blocked.")
        }
        val host = url.host?.trim().orEmpty()
        if (host.isEmpty() || host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) {
            throw FetchException(Reason.BLOCKED_ADDRESS, "Links to this device or your local network are blocked.")
        }
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: Exception) {
            throw FetchException(Reason.NETWORK, "Couldn't find that website.")
        }
        if (addresses.isEmpty() || addresses.any { isPrivate(it) }) {
            throw FetchException(Reason.BLOCKED_ADDRESS, "Links to this device or your local network are blocked.")
        }
    }

    fun isPrivate(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return true
        val b = address.address
        return when (address) {
            is Inet4Address -> {
                val first = b[0].toInt() and 0xFF
                val second = b[1].toInt() and 0xFF
                first == 0 || // "this network"
                    (first == 100 && second in 64..127) || // carrier-grade NAT
                    (first == 192 && second == 0 && (b[2].toInt() and 0xFF) == 0) || // IETF protocol assignments
                    (first == 198 && (second == 18 || second == 19)) || // benchmarking
                    first >= 240 // reserved and broadcast
            }
            is Inet6Address -> {
                val first = b[0].toInt() and 0xFF
                (first and 0xFE) == 0xFC // unique local fc00::/7
            }
            else -> true
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw FetchException(Reason.TOO_LARGE, "The file is too large.")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
