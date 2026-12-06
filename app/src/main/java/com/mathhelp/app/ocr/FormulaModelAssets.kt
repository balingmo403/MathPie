package com.mathhelp.app.ocr

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Versioned private model cache; the first copy is verified before ORT opens it. */
class FormulaModelAssets(private val context: Context) {
    val config: JSONObject = context.assets.open("models/latex/config.json").bufferedReader().use {
        JSONObject(it.readText())
    }

    fun materialize(name: String): File {
        val record = config.getJSONObject("files").getJSONObject(name)
        val sha = record.getString("sha256")
        val directory = File(context.noBackupFilesDir, "formula-models").apply { mkdirs() }
        val target = File(directory, "${sha.take(16)}-$name")
        if (target.isFile && target.length() == record.getLong("bytes")) return target
        val temporary = File(directory, "${target.name}.tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.assets.open("models/latex/$name").use { input ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            check(actual == sha && temporary.length() == record.getLong("bytes")) {
                "公式模型文件校验失败，请重新安装应用"
            }
            check(temporary.renameTo(target)) { "无法保存公式模型，请检查手机可用空间" }
            return target
        } finally { temporary.delete() }
    }

    fun vocabulary(): Map<Int, String> {
        val tokenizer = JSONObject(materialize("tokenizer.json").readText())
        val vocab = tokenizer.getJSONObject("model").getJSONObject("vocab")
        return vocab.keys().asSequence().associate { key -> vocab.getInt(key) to key }
    }
}
