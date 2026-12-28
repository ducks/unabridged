package dev.getmoist.unabridged.transfers

import java.io.File

// All paths share a private filesystem. File.renameTo uses rename(2) on Android.
fun publishDirectory(file: File, work: File, dir: File) {
    require(!dir.exists())
    val first = File(work, "0")
    if (!first.exists()) {
        require(file.isFile && file.renameTo(first))
    }
    require(work.renameTo(dir))
}

fun recoverPublication(work: File, dir: File, file: File) {
    // A single file was moved out of staging, but its directory was not published yet.
    if (!file.exists() && !dir.exists() && File(work, "0").isFile && File(work, "names").isFile)
        require(work.renameTo(dir))
}
