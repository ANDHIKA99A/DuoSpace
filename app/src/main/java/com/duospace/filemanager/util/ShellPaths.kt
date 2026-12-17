package com.duospace.filemanager.util

/** URIs for items reached through the shell (Shizuku) backend: "shizuku://shell/<absolute path>". */
object ShellPaths {
    const val PREFIX = "shizuku://shell"

    fun isShell(uri: String): Boolean = uri.startsWith(PREFIX)

    fun uriOf(path: String): String = PREFIX + path

    fun pathOf(uri: String): String = uri.removePrefix(PREFIX)
}
