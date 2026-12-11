// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.NatiqClipboardLock
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

internal const val CLIPBOARD_MEDIA_PREFIX = "natiq-media:"
private const val MEDIA_SEGMENT = "natiq-media"

internal fun parseClipboardMediaUuid(value: String): UUID? =
    runCatching { UUID.fromString(value) }.getOrNull()?.takeIf { it.toString() == value }

internal fun parseProtectedClipboardFilename(filename: String?): UUID? =
    filename?.takeIf { it.startsWith(CLIPBOARD_MEDIA_PREFIX) }
        ?.removePrefix(CLIPBOARD_MEDIA_PREFIX)?.let(::parseClipboardMediaUuid)

internal fun isClipboardImageMime(value: String): Boolean =
    value.startsWith("image/") && value.length in 7..127 &&
        value.substringAfter('/').all { it in 'a'..'z' || it in '0'..'9' || it in ".+-_" }

internal fun protectedClipboardUri(context: Context, id: UUID): Uri =
    Uri.Builder().scheme("content").authority(context.packageName + ".clipprovider")
        .appendPath(MEDIA_SEGMENT).appendPath(id.toString()).build()

internal fun protectedClipboardUriId(context: Context, uri: Uri): UUID? {
    if (uri.pathSegments.size != 2 || uri.pathSegments.first() != MEDIA_SEGMENT) return null
    val id = parseClipboardMediaUuid(uri.pathSegments[1]) ?: return null
    return id.takeIf { protectedClipboardUri(context, it) == uri }
}

class ClipboardContentProvider : FileProvider() {
    private fun isMedia(uri: Uri) = uri.pathSegments.firstOrNull() == MEDIA_SEGMENT

    private fun permits(ctx: Context, uri: Uri, pid: Int, uid: Int): Boolean =
        !NatiqClipboardLock.isLocked(ctx) && (uid == Process.myUid() ||
            ctx.checkUriPermission(uri, pid, uid, Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)

    override fun getType(uri: Uri): String? {
        if (!isMedia(uri)) return super.getType(uri)
        val ctx = context ?: return null
        if (!permits(ctx, uri, Binder.getCallingPid(), Binder.getCallingUid())) return null
        val id = protectedClipboardUriId(ctx, uri) ?: return null
        return ClipboardDao.getInstance(ctx)?.protectedMediaInfo(id)?.mimeTypes?.firstOrNull(::isClipboardImageMime)
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        if (!isMedia(uri)) return super.query(uri, projection, selection, selectionArgs, sortOrder)
        val columns = (projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        val cursor = MatrixCursor(columns.toTypedArray(), 1)
        val ctx = context ?: return cursor
        val pid = Binder.getCallingPid()
        val uid = Binder.getCallingUid()
        if (!permits(ctx, uri, pid, uid)) return cursor
        val id = protectedClipboardUriId(ctx, uri) ?: return cursor
        val dao = ClipboardDao.getInstance(ctx) ?: return cursor
        val size = dao.protectedMediaLength(id) ?: return cursor
        val type = dao.protectedMediaInfo(id)?.mimeTypes?.firstOrNull(::isClipboardImageMime) ?: return cursor
        if (!permits(ctx, uri, pid, uid)) return cursor
        cursor.addRow(columns.map {
            if (it == OpenableColumns.SIZE) size else "clipboard." + type.substringAfter('/').substringAfterLast('.')
        })
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: throw FileNotFoundException()
        if (NatiqClipboardLock.isLocked(ctx)) throw FileNotFoundException("Clipboard is locked")
        if (!isMedia(uri)) return super.openFile(uri, mode)
        if (mode != "r" || BuildConfig.BUILD_TYPE != "preview" || Build.VERSION.SDK_INT < 26)
            throw FileNotFoundException("Clipboard media unavailable")
        val id = protectedClipboardUriId(ctx, uri) ?: throw FileNotFoundException("Clipboard media unavailable")
        val pid = Binder.getCallingPid()
        val uid = Binder.getCallingUid()
        val canRead = { permits(ctx, uri, pid, uid) }
        if (!canRead()) throw FileNotFoundException("Clipboard media unavailable")
        val dao = ClipboardDao.getInstance(ctx) ?: throw FileNotFoundException("Clipboard media unavailable")
        return openProtectedMedia(ctx, dao, id, canRead)
    }

    @RequiresApi(26)
    private fun openProtectedMedia(
        context: Context, dao: ClipboardDao, id: UUID, canRead: () -> Boolean,
    ): ParcelFileDescriptor {
        if (!readers.tryAcquire()) throw FileNotFoundException("Clipboard media unavailable")
        var reader: ProtectedClipboardMediaReader? = null
        try {
            val allowed = { canRead() && dao.protectedMediaInfo(id) != null }
            val bytes = dao.readProtectedMedia(id, canRead)
            val handle = ProtectedClipboardMediaReader(bytes, allowed) { readers.release() }
            reader = handle
            val storage = context.getSystemService(StorageManager::class.java)
                ?: throw FileNotFoundException("Clipboard media unavailable")
            return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,
                handle, worker)
        } catch (_: Exception) {
            if (reader == null) readers.release() else reader.onRelease()
            throw FileNotFoundException("Clipboard media unavailable")
        }
    }

    private companion object {
        val readers = Semaphore(2)
        val worker by lazy { Handler(HandlerThread("NATIQClipboardMedia").apply { start() }.looper) }
    }
}

@RequiresApi(26)
internal class ProtectedClipboardMediaReader(
    private val bytes: ByteArray,
    private val canRead: () -> Boolean,
    private val released: () -> Unit,
) : ProxyFileDescriptorCallback() {
    private val closed = AtomicBoolean(false)

    @Synchronized override fun onGetSize(): Long {
        checkAccess()
        return bytes.size.toLong()
    }

    @Synchronized override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        checkAccess()
        if (offset < 0 || size < 0 || size > data.size) throw ErrnoException("read", OsConstants.EINVAL)
        if (offset >= bytes.size) return 0
        val start = offset.toInt()
        val count = minOf(size, bytes.size - start)
        bytes.copyInto(data, 0, start, start + count)
        try {
            checkAccess()
        } catch (e: ErrnoException) {
            data.fill(0, 0, count)
            throw e
        }
        return count
    }

    @Synchronized override fun onRelease() {
        if (closed.compareAndSet(false, true)) {
            bytes.fill(0)
            released()
        }
    }

    private fun checkAccess() {
        val allowed = !closed.get() && try { canRead() } catch (_: RuntimeException) { false }
        if (!allowed) {
            onRelease()
            throw ErrnoException("read", OsConstants.EACCES)
        }
    }
}
