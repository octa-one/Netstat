package aam.netstat.internal.util

import com.squareup.moshi.Moshi

/**
 * The library's single [Moshi] instance.
 *
 * Deliberately a plain singleton rather than something you resolve from the Dagger graph: it takes
 * no configuration and has no dependencies, while most of its users — top-level adapter properties
 * in the exporters, [aam.netstat.internal.export.HeaderParser], the certificate/pinning codecs and
 * Compose previews — are file-level declarations that cannot be injected. Those reached into
 * `NetstatDelegateImpl.component` instead, which made them throw before `Netstat.init()` and
 * unusable from JVM unit tests.
 *
 * `NetstatModule` still provides this same instance, so constructor injection (e.g.
 * [aam.netstat.internal.data.TransactionRepository]) is unchanged and the process has exactly one
 * [Moshi].
 */
internal object NetstatJson {
    val moshi: Moshi = Moshi.Builder().build()
}
