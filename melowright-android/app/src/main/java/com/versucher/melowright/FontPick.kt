package com.versucher.melowright

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File

class FontPick : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (b == null) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (res == RESULT_OK && uri != null) try {
            val raw = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "font.ttf"
            val name = raw.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
            require(name.endsWith(".ttf", true) || name.endsWith(".otf", true))
            val tmp = File(cacheDir, "font.tmp")
            contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            requireNotNull(Typeface.Builder(tmp).build())
            val dir = File(filesDir, "fonts").apply { mkdirs() }
            tmp.copyTo(File(dir, name), overwrite = true)
            tmp.delete()
            startService(Intent(this, StripService::class.java)
                .putExtra("fkey", intent.getStringExtra("key")).putExtra("fval", "file:" + name))
        } catch (e: Exception) {
            Toast.makeText(this, "Not a usable .ttf / .otf file", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
