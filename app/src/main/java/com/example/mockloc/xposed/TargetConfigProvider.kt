package com.example.mockloc.xposed

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.example.mockloc.data.PreferencesRepository

/**
 * 跨进程配置读取桥。
 *
 * Xposed 模块运行在“目标 App”的进程里（如微信），无法直接读本 App 的
 * SharedPreferences。这里把配置做成一个对外暴露的只读 ContentProvider，
 * 模块端用 ContentResolver 查询即可拿到用户在设置页填的目标包名。
 *
 * 查询 URI：content://com.example.mockloc.targetconfig/targets
 * 返回列：targets（一个字符串，逗号分隔的原始输入）
 *
 * 只读，无写接口，不泄露定位数据，仅暴露用户主动填写的包名文本。
 */
class TargetConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val value = try {
            context?.let { PreferencesRepository(it).targetPackages } ?: ""
        } catch (t: Throwable) {
            ""
        }
        return MatrixCursor(arrayOf(COLUMN_TARGETS)).apply {
            addRow(arrayOf(value))
        }
    }

    override fun getType(uri: Uri): String? = "vnd.android.cursor.item/vnd.mockloc.targets"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.example.mockloc.targetconfig"
        const val COLUMN_TARGETS = "targets"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/targets")
    }
}
