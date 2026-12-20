package aam.netstat.internal

import androidx.core.content.FileProvider

/**
 * Shares exports. A class of its own because the manifest merger keys providers by class name: an app
 * that declares `androidx.core.content.FileProvider` itself would otherwise fail to merge with ours.
 */
internal class NetstatFileProvider : FileProvider()
