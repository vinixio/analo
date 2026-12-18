package app.analo.domain.source

import java.net.URI

/** A user-provided, authorized IPTV source (PRD F01). Secrets never appear in toString(). */
sealed interface SourceConfig {
    data class M3uPlaylist(val url: String) : SourceConfig {
        override fun toString() = "M3uPlaylist(${Redaction.endpoint(url)})"
    }

    data class XtreamCodes(val server: String, val username: String, val password: String) : SourceConfig {
        override fun toString() = "XtreamCodes(${Redaction.endpoint(server)})"
    }
}

enum class SourceIssue { InvalidUrl, MissingUsername, MissingPassword }

object SourceValidator {
    fun validate(config: SourceConfig): List<SourceIssue> = buildList {
        when (config) {
            is SourceConfig.M3uPlaylist -> if (!isHttpUrl(config.url)) add(SourceIssue.InvalidUrl)
            is SourceConfig.XtreamCodes -> {
                if (!isHttpUrl(config.server)) add(SourceIssue.InvalidUrl)
                if (config.username.isBlank()) add(SourceIssue.MissingUsername)
                if (config.password.isBlank()) add(SourceIssue.MissingPassword)
            }
        }
    }

    private fun isHttpUrl(value: String): Boolean = runCatching {
        val uri = URI(value.trim())
        (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}

object Redaction {
    /** Keeps only scheme, host and port: drops credentials, paths and query tokens. */
    fun endpoint(url: String): String = runCatching {
        val uri = URI(url.trim())
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        "${uri.scheme}://${uri.host}$port"
    }.getOrDefault("<invalid>")
}
