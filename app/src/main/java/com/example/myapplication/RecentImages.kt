package com.example.myapplication


import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class RecentImage(val id: Long, val uri: Uri, val dateAdded: Long)

fun queryRecentImages(context: Context, limit: Int = 50): List<RecentImage> {
    val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.DATE_ADDED
    )
    val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
    val images = mutableListOf<RecentImage>()

    context.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        projection, null, null, sortOrder
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        while (cursor.moveToNext() && images.size < limit) {
            val id = cursor.getLong(idCol)
            val uri = ContentUris.withAppendedId(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
            )
            images.add(RecentImage(id, uri, cursor.getLong(dateCol)))
        }
    }
    return images
}