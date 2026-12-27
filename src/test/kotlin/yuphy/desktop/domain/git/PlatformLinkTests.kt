// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.git

import yuphy.desktop.testing.*

internal fun platformLinkTests() {
    test("Git platform separates transport from the explicitly pinned browser origin") {
        for (bad in
            listOf(
                "http://host/x",
                "file:///tmp/project",
                "C:/x",
                "ext::other",
                "https://user:pass@host/x",
                "ssh://a:pass@host/r",
                "https://host/%2e%2e/x",
                "-host:repo",
                "https://host/project?token=x",
                "git@host:path\nother",
                "host:../name",
                "https://host/a%2Fb",
            )) same(null, GitEndpoint.parse(bad))
        val address = GitEndpoint.parse("ssh://git@internal.example:2222/team/sub/Проект.git")!!
        same("internal.example:2222", address.host)
        same(listOf("team", "sub"), address.groups)
        same("Проект", address.repository)
        val https = GitEndpoint.parse("https://host:8443/g/My%20Project.git")!!
        same("My Project", https.repository)
        yes(!https.ssh && GitEndpoint.parse("git@host:repo.git")!!.ssh)
        val p =
            PlatformProfile(
                origin = "https://sso.example:8443",
                patterns =
                    mapOf(
                        WebPage.CREATE to
                            "https://{host}/{namespace}/{repository}/new?from={sourceBranch}&to={targetBranch}",
                        WebPage.REQUEST to "/{project}/{prId}/{commit}/{taskId}",
                    ),
            )
        val link = PlatformLinks(p)
        val data = LinkValues(address, "feature/я&test", "main", "abc", "job", 4)
        same(
            "https://sso.example:8443/team/sub/%D0%9F%D1%80%D0%BE%D0%B5%D0%BA%D1%82/new?from=feature%2F%D1%8F%26test&to=main",
            link.expand(WebPage.CREATE, data),
        )
        same("https://sso.example:8443/team/4/abc/job", link.expand(WebPage.REQUEST, data))
        yes(runCatching { link.expand(WebPage.REQUEST, data.copy(number = null)) }.isFailure)
    }
    test("Website templates and pasted links cannot change host, insert credentials or redirects") {
        val base = "https://git.example"
        val p = PlatformProfile(origin = base)
        val links = PlatformLinks(p)
        for (url in
            listOf(
                "javascript:alert(1)",
                "https://git.example.other/r",
                "https://git.example@other.example/r",
                "https://git.example:443/new",
                "$base/\u0000",
                "$base//other",
                "$base/%2Fother",
                "$base/%2e%2e/new",
                "$base/pr#token",
                "$base/pr?redirect=other",
                "$base/pr?go=https%3A%2F%2Fother",
                "$base/pr?access_token=v",
                "$base/pr?x=%0A",
                "$base/%255cnew",
            )) {
            yes(runCatching { links.trusted(url) }.isFailure, url)
        }
        for (pattern in
            listOf("//other/path", "https://{repository}/new", "/pr?x={unknown}", "/{prId}")) {
            val template = PlatformLinks(p.copy(patterns = mapOf(WebPage.CREATE to pattern)))
            yes(
                runCatching {
                        template.expand(
                            WebPage.CREATE,
                            LinkValues(GitEndpoint.parse("git@host:repo.git")!!),
                        )
                    }
                    .isFailure
            )
        }
    }
}
