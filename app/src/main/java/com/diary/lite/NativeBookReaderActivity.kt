package com.diary.lite

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** 从阅记启动参考项目的原生分页阅读界面。 */
class NativeBookReaderActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bookId = intent.getStringExtra("book_id").orEmpty()
        val book = BookStore(this).get(bookId)
        if (book == null) {
            finish()
            return
        }
        // 把阅记书架里的阅读进度灌进参考阅读页的偏好，续读位置一致
        getSharedPreferences("wereadlite", MODE_PRIVATE)
            .edit()
            .putString("lp_" + book.id, book.lastReadChapter.toString() + "|" +
                book.lastReadOffset + "|" + System.currentTimeMillis())
            .commit()
        val inner = Intent(this, com.modu.wereadlite.ReaderActivity::class.java)
            .putExtra("bookId", book.id)
            .putExtra("title", book.title)
            .putExtra("author", book.author)
            .putExtra("cover", "")
        startActivity(inner)
        finish()
    }
}
