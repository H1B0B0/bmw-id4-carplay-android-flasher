// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.robolectric.android.controller.ContentProviderController
import java.io.File
import java.io.InputStream

/** Provides read-only, file-backed picker results from the test application's cache. */
internal fun pickerFixture(context: Context, name: String, input: InputStream): Uri {
    val file = File.createTempFile("picker-", ".fixture", context.cacheDir)
    file.outputStream().use { input.copyTo(it) }
    val authority = "org.id4.studio.fixture.${file.nameWithoutExtension}"
    val type = if (name.endsWith(".zip")) "application/zip" else "application/json"
    ContentProviderController.of(PickerFixtureProvider(file, type)).create(authority)
    return Uri.Builder().scheme("content").authority(authority).appendPath(name).build()
}

private class PickerFixtureProvider(private val file: File, private val type: String) : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = type

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        require(mode == "r")
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(descriptor, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
