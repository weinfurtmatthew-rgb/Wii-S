package app.wiis.emulator

import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

/** What is said when a site can't be reached. */
const val NO_INTERNET = "No internet connection."
const val ACHIEVEMENTS_FAILED = "Couldn't load achievements."

/**
 * True when [e] is the network failing: unknown host, no route, refused, reset or timed out, also
 * while TLS is at work. A certificate that isn't trusted is not.
 */
fun isNoConnection(e: Throwable): Boolean = when (e) {
    is UnknownHostException, is SocketException, is InterruptedIOException -> true
    is SSLException -> e !is SSLPeerUnverifiedException && generateSequence<Throwable>(e) { it.cause }.none { it is CertificateException }
    else -> false
}
