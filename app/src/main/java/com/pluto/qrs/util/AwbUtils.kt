package com.pluto.qrs.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

object AwbUtils {

    private val DIRECT_12_DIGIT_REGEX = Regex("""\b\d{12}\b""")

    /**
     * Extracts all unique 12-digit AWB numbers from the given input string in order of appearance.
     * Handles direct 12-digit numbers as well as numbers split by OCR spaces/artifacts (e.g. "T 630673652 109").
     */
    fun extractAwbs(input: String): List<String> {
        if (input.isBlank()) return emptyList()
        val results = mutableListOf<String>()

        // 1. Direct 12-digit regex match
        DIRECT_12_DIGIT_REGEX.findAll(input).forEach {
            results.add(it.value)
        }

        // 2. Line-by-line digit extraction for OCR outputs with spaces/artifacts
        input.lines().forEach { line ->
            val digits = line.filter { it.isDigit() }
            if (digits.length == 12) {
                results.add(digits)
            } else if (digits.length > 12) {
                Regex("""\d{12}""").findAll(digits).forEach {
                    results.add(it.value)
                }
            }
        }

        return results.distinct()
    }

    /**
     * Formats a list of AWBs into a multiline string (one AWB per line).
     */
    fun formatAwbsForSharing(awbs: List<String>): String {
        return awbs.joinToString("\n")
    }

    /**
     * Copies the given text to system clipboard and notifies the user.
     */
    fun copyToClipboard(context: Context, text: String, toastMessage: String = "Copied to clipboard") {
        if (text.isBlank()) {
            Toast.makeText(context, "No AWBs to copy", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("AWB Numbers", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    /**
     * Shares the formatted AWB string to WhatsApp if available, or opens system share sheet.
     */
    fun shareToWhatsApp(context: Context, text: String) {
        if (text.isBlank()) {
            Toast.makeText(context, "No AWBs to share", Toast.LENGTH_SHORT).show()
            return
        }

        val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage("com.whatsapp")
        }

        try {
            context.startActivity(whatsappIntent)
        } catch (e: Exception) {
            // Fallback to WhatsApp Business or general intent chooser
            val whatsappBusinessIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage("com.whatsapp.w4b")
            }
            try {
                context.startActivity(whatsappBusinessIntent)
            } catch (e2: Exception) {
                // Fallback to standard system share sheet
                val chooserIntent = Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }, "Share AWB Numbers")
                context.startActivity(chooserIntent)
            }
        }
    }
}
