// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.nio.charset.StandardCharsets
import yuphy.desktop.testing.*

internal fun blockReviewTests() {
    test("splicing a block keeps tabs, BOM, mixed line endings and repeated context intact") {
        val before = "\tстарое\r\nA\nold\r\nA\r\nend"
        val after = "\tновое\r\nA\n\tone\n\ttwo\r\nA\r\nlast"
        val block = TabContent.compare("demo.kt", before, after).blocks[1]
        val bom = "\uFEFF"
        val old = (bom + before).toByteArray()
        val now = (bom + after).toByteArray()
        same(
            bom + "\tновое\r\nA\nold\r\nA\r\nlast",
            String(BlockReview.splice(now, block.after, old, block.before), StandardCharsets.UTF_8),
        )
        same(
            bom + "\tстарое\r\nA\n\tone\n\ttwo\r\nA\r\nend",
            String(BlockReview.splice(old, block.before, now, block.after), StandardCharsets.UTF_8),
        )
    }
    test("a removed last line leaves the previous line ending intact") {
        val block = TabContent.compare("file.txt", "x\n", "x\r\nlast\r\n").blocks.single()
        val kept =
            BlockReview.splice(
                "x\r\nlast\r\n".toByteArray(),
                block.after,
                "x\n".toByteArray(),
                block.before,
            )
        same("x\r\n", String(kept, StandardCharsets.UTF_8))
    }
    test("splicing an insertion or deletion also restores the last line separator") {
        fun roundTrip(before: String, after: String) {
            val block = TabContent.compare("file.txt", before, after).blocks.single()
            val original = before.toByteArray()
            val modified = after.toByteArray()
            yes(
                modified.contentEquals(
                    BlockReview.splice(original, block.before, modified, block.after)
                ),
                after,
            )
            yes(
                original.contentEquals(
                    BlockReview.splice(modified, block.after, original, block.before)
                ),
                before,
            )
        }
        for (line in listOf("\n", "\r\n")) {
            for (end in listOf("", line)) {
                roundTrip("x" + end, "x" + line + "last" + end)
                roundTrip("x" + line + "last" + end, "x" + end)
                roundTrip("x" + end, "first" + line + "x" + end)
                roundTrip("x" + line + "y" + end, "x" + line + "insert" + line + "y" + end)
                roundTrip("", "one" + end)
                roundTrip("one" + end, "")
            }
            roundTrip("x", "x" + line + "last" + line)
            roundTrip("x" + line, "x" + line + line)
        }
    }
}
