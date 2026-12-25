// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbException
import yuphy.engine.common.Product
import yuphy.engine.common.Secrecy
import yuphy.engine.file.SkippedFolders
import yuphy.engine.git.Git
import yuphy.engine.git.GitStyle

/**
 * A store of git apart from the repository of the user: it holds the files as they were before a
 * question and as the agent has left them. Neither the repository nor its index or branches are
 * touched.
 */
internal class MirrorStore(app: AppServices, private val base: Path, private val dir: Path) :
    MirrorContents {
    private val git = Git(app)
    private val store: Path = dir.resolve("store.git")

    /**
     * The files as they are now. [commit] holds them, [head] is the last commit of the user, [left]
     * are the ones that do not leave this computer.
     */
    class Shot(
        val commit: String,
        val tree: String,
        val head: String,
        val branch: String,
        val left: List<String>,
        val files: Int,
        val bytes: Long,
    )

    /**
     * A changed file between two commits; ids of the contents consist of zeros when there is none.
     */
    class Entry(
        val path: String,
        val old: String,
        val new: String,
        val mode: String,
        val kind: Char,
    ) {
        val deleted
            get() = kind == 'D'

        val existed
            get() = old.any { it != '0' }
    }

    /** Root of the repository the project belongs to, or null when there is none. */
    val root: Path? by lazy {
        git.run(base, "rev-parse", "--show-toplevel").let {
            if (it.ok()) Path.of(it.text().trim()) else null
        }
    }

    /** "modules/shop/" when the project is a folder inside the repository. */
    val inside: String by lazy {
        if (root == null) "" else git.run(base, "rev-parse", "--show-prefix").text().trim()
    }

    private val objects: Path? by lazy {
        if (root == null) null
        else
            base
                .resolve(git.run(base, "rev-parse", "--git-path", "objects").text().trim())
                .normalize()
    }

    private fun run(env: Map<String, String>, input: ByteArray?, vararg args: String): Git.Raw =
        git.raw(
            if (env.containsKey("GIT_DIR") && !env.containsKey("GIT_WORK_TREE")) store else base,
            env,
            input,
            *args,
        )

    /** Git in the store: commits and packs. */
    fun inStore(vararg args: String, input: ByteArray? = null) =
        run(mapOf("GIT_DIR" to store.toString()), input, *args)

    private fun prepare() {
        if (!Files.isDirectory(store)) {
            Files.createDirectories(dir)
            git.run(dir, "init", "-q", "--bare", store.toString()).let {
                if (!it.ok()) throw BbException(it.text().trim())
            }
        }
        val info = Files.createDirectories(store.resolve("info"))
        // a folder without git has no .gitignore to tell what is not worth copying
        Files.writeString(
            info.resolve("exclude"),
            SkippedFolders.NAMES.sorted().joinToString("") { "$it/\n" },
        )
        val own = objects
        val also =
            Files.createDirectories(store.resolve("objects").resolve("info")).resolve("alternates")
        if (own == null) Files.deleteIfExists(also)
        else Files.writeString(also, own.toString().replace('\\', '/') + "\n")
    }

    /** Git over the files of the project, with an index of its own; new objects go to the store. */
    private fun over(index: Path): Map<String, String> =
        if (root == null)
            mapOf(
                "GIT_DIR" to store.toString(),
                "GIT_WORK_TREE" to base.toString(),
                "GIT_INDEX_FILE" to index.toString(),
            )
        else
            mapOf(
                "GIT_INDEX_FILE" to index.toString(),
                "GIT_OBJECT_DIRECTORY" to store.resolve("objects").toString(),
                "GIT_ALTERNATE_OBJECT_DIRECTORIES" to objects.toString(),
            )

    private fun names(z: ByteArray): List<String> =
        String(z, Charsets.UTF_8).split('\u0000').filter { it.isNotEmpty() }

    private fun zeros(names: List<String>): ByteArray =
        names.joinToString("") { "$it\u0000" }.toByteArray()

    /** Looks at the files. Nobody else may do it at the same time. */
    fun shot(): Shot =
        synchronized(LOCK) {
            prepare()
            val left = ArrayList<String>()
            val now = over(dir.resolve("now.index"))
            val was = over(dir.resolve("head.index"))
            val head =
                root != null && git.run(base, "rev-parse", "-q", "--verify", "HEAD^{commit}").ok()
            beginWithHead(head, now, was)
            // Git rejects a pathspec with no tracked paths, including an empty subproject.
            if (
                head &&
                    run(now, null, "ls-files", "-z", "--", ".").must("ls-files").out().isNotEmpty()
            )
                run(now, null, "add", "-u", "--", ".").must("add")
            addNewFiles(now, left)
            // what is in git, but should not be: keys and very large files
            fun drop(names: List<String>) {
                if (names.isEmpty()) return
                left.addAll(names)
                for (index in listOf(now, was)) run(
                        index,
                        zeros(names),
                        "update-index",
                        "--force-remove",
                        "-z",
                        "--stdin",
                    )
                    .must("update-index")
            }
            drop(
                names(run(now, null, "ls-files", "-c", "-z", "--", ".").must("ls-files").out())
                    .filter { Secrecy.isSecretFile(it) }
            )
            var tree = tree(now)
            var sizes = sizes(tree)
            val large = sizes.filter { it.second > LARGE }.map { it.first }
            if (large.isNotEmpty()) {
                drop(large)
                tree = tree(now)
                sizes = sizes(tree)
            }
            val before =
                commit(
                    if (head) tree(was) else tree,
                    null,
                    "The last commit on the user's computer" + if (head) subject() else "",
                )
            Shot(
                commit(tree, before, "The files on the user's computer now"),
                tree,
                before,
                if (root == null) "" else GitStyle.currentBranch(base),
                left.distinct(),
                sizes.size,
                sizes.sumOf { it.second },
            )
        }

    private fun beginWithHead(head: Boolean, now: Map<String, String>, was: Map<String, String>) {
        if (head) {
            for (index in listOf(now, was)) run(index, null, "read-tree", "--reset", "HEAD")
                .must("read-tree")
        } else {
            Files.deleteIfExists(dir.resolve("head.index"))
            Files.deleteIfExists(dir.resolve("now.index"))
        }
    }

    /** Files that git does not know yet, apart from the ones that must not leave this computer. */
    private fun addNewFiles(now: Map<String, String>, left: MutableList<String>) {
        val new =
            names(
                    run(now, null, "ls-files", "-o", "--exclude-standard", "-z", "--", ".")
                        .must("ls-files")
                        .out()
                )
                .filter { n ->
                    val worth =
                        !n.endsWith("/") &&
                            n.split('/').dropLast(1).none { it in SkippedFolders.NAMES }
                    val small =
                        worth &&
                            runCatching { Files.size(base.resolve(n)) <= LARGE }.getOrDefault(false)
                    if (worth && (!small || Secrecy.isSecretFile(n))) left.add(n)
                    small && !Secrecy.isSecretFile(n)
                }
        if (new.isNotEmpty())
            run(now, zeros(new), "update-index", "--add", "-z", "--stdin").must("update-index")
    }

    private fun tree(index: Map<String, String>): String {
        val out =
            if (inside.isEmpty()) run(index, null, "write-tree")
            else run(index, null, "write-tree", "--prefix=$inside")
        if (out.ok()) return out.text().trim()
        // a folder that has nothing in the last commit
        return if (inside.isNotEmpty())
            inStore("mktree", input = ByteArray(0)).must("mktree").text().trim()
        else out.must("write-tree").text()
    }

    private fun subject(): String =
        git.run(base, "log", "-1", "--format=%s").text().trim().let {
            if (it.isEmpty()) "" else ": $it"
        }

    private fun sizes(tree: String): List<Pair<String, Long>> =
        names(inStore("ls-tree", "-r", "-l", "-z", "--full-tree", tree).must("ls-tree").out())
            .mapNotNull { l ->
                val (info, name) = l.split('\t', limit = 2)
                info.trim().split(Regex("\\s+")).getOrNull(3)?.toLongOrNull()?.let { name to it }
            }

    /** The same files give the same commit, so nothing is sent twice. */
    private fun commit(tree: String, parent: String?, message: String): String {
        val env =
            mapOf(
                "GIT_DIR" to store.toString(),
                "GIT_AUTHOR_NAME" to NAME,
                "GIT_AUTHOR_EMAIL" to MAIL,
                "GIT_COMMITTER_NAME" to NAME,
                "GIT_COMMITTER_EMAIL" to MAIL,
                "GIT_AUTHOR_DATE" to "1700000000 +0000",
                "GIT_COMMITTER_DATE" to "1700000000 +0000",
            )
        return run(
                env,
                null,
                "commit-tree",
                tree,
                *(if (parent == null) emptyArray() else arrayOf("-p", parent)),
                "-m",
                message,
            )
            .must("commit-tree")
            .text()
            .trim()
    }

    // -------------------------------------------------------------- packing --

    /** Everything of a [shot] that [known] commits do not have; empty when there is nothing new. */
    fun pack(shot: Shot, known: List<String>): ByteArray =
        synchronized(LOCK) {
            val pack = dir.resolve("up.bundle")
            inStore("update-ref", "refs/up/head", shot.head).must("update-ref")
            inStore("update-ref", "refs/up/now", shot.commit).must("update-ref")
            val made =
                inStore(
                    "bundle",
                    "create",
                    "-q",
                    pack.toString(),
                    "refs/up/head",
                    "refs/up/now",
                    *known.map { "^$it" }.toTypedArray(),
                )
            val all =
                if (made.ok()) Files.readAllBytes(pack)
                else if ("empty bundle" in made.err()) ByteArray(0)
                else throw BbException("git bundle: " + made.err())
            Files.deleteIfExists(pack)
            all
        }

    fun unpack(bytes: ByteArray, refs: List<String>) =
        synchronized(LOCK) {
            prepare()
            val pack = dir.resolve("down.bundle")
            Files.write(pack, bytes)
            inStore(
                    "fetch",
                    "-q",
                    "--no-tags",
                    pack.toString(),
                    *refs.map { "+$it:$it" }.toTypedArray(),
                )
                .must("fetch")
            Files.deleteIfExists(pack)
            Unit
        }

    /** The name of a branch as git allows it, or "work". */
    fun branchName(name: String): String =
        if (name.isNotEmpty() && git.run(base, "check-ref-format", "refs/heads/$name").ok()) name
        else "work"

    // -------------------------------------------------------------- reading --

    /** Commits after [from] up to [to], the oldest first. */
    fun commits(from: String, to: String): List<String> =
        inStore("rev-list", "--reverse", "--first-parent", "$from..$to")
            .must("rev-list")
            .text()
            .lines()
            .filter { it.isNotBlank() }

    fun message(commit: String): String =
        inStore("log", "-1", "--format=%B", commit).must("log").text().trim()

    fun changes(from: String, to: String): List<Entry> {
        val p =
            names(
                inStore(
                        "diff-tree",
                        "-r",
                        "-z",
                        "--raw",
                        "--no-renames",
                        "--no-commit-id",
                        from,
                        to,
                    )
                    .must("diff-tree")
                    .out()
            )
        // ":100644 100644 old new M", then the path
        return p.chunked(2)
            .filter { it.size == 2 }
            .map { (info, path) ->
                info.removePrefix(":").split(' ').let { Entry(path, it[2], it[3], it[1], it[4][0]) }
            }
    }

    /** Ids of the contents of all the files in a tree. */
    override fun contents(tree: String): Map<String, String> =
        names(inStore("ls-tree", "-r", "-z", "--full-tree", tree).must("ls-tree").out())
            .associate { l -> l.substringAfter('\t') to l.substringBefore('\t').split(' ')[2] }

    override fun blobs(ids: List<String>): Map<String, ByteArray> {
        val want = ids.distinct().filter { id -> id.any { it != '0' } }
        if (want.isEmpty()) return emptyMap()
        val all =
            inStore("cat-file", "--batch", input = want.joinToString("") { "$it\n" }.toByteArray())
                .must("cat-file")
                .out()
        val out = HashMap<String, ByteArray>()
        var at = 0
        while (at < all.size) {
            val end = all.nextIndexOf('\n'.code.toByte(), at)
            if (end < 0) break
            val head = String(all, at, end - at).split(' ')
            at = end + 1
            val size = head.getOrNull(2)?.toIntOrNull() ?: continue // "missing"
            out[head[0]] = all.copyOfRange(at, at + size)
            at += size + 1
        }
        return out
    }

    /** Joins two changes of one text, or gives null when they touch the same lines. */
    override fun join(mine: ByteArray, old: ByteArray, theirs: ByteArray): ByteArray? {
        if (listOf(mine, old, theirs).any { it.contains(0) }) return null
        val t = Files.createTempDirectory(dir, "join")
        try {
            val f =
                listOf(mine, old, theirs).mapIndexed { i, b ->
                    Files.write(t.resolve("$i"), b).toString()
                }
            val out = git.raw(t, emptyMap(), null, "merge-file", "-p", f[0], f[1], f[2])
            return if (out.ok()) out.out() else null
        } finally {
            t.toFile().deleteRecursively()
        }
    }

    companion object {
        const val NAME = Product.NAME
        const val MAIL = "agent@localhost"
        private val LOCK = Any()
        /** A file larger than this stays here. */
        private const val LARGE = 20_000_000L

        fun Git.Raw.must(what: String): Git.Raw =
            if (ok()) this
            else throw BbException("git $what: " + err().ifEmpty { code().toString() })
    }
}

/** The place of a byte at [from] or after it, or -1. */
internal fun ByteArray.nextIndexOf(b: Byte, from: Int): Int {
    for (i in from until size) if (this[i] == b) return i
    return -1
}
