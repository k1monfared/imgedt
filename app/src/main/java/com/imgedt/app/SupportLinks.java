package com.imgedt.app;

/** Ways to support ImgEdt, the same as the author's sponsor page. */
final class SupportLinks {

    static final class Link {
        final String name;
        final String blurb;
        final String url;

        Link(String name, String blurb, String url) {
            this.name = name;
            this.blurb = blurb;
            this.url = url;
        }
    }

    static final Link[] ALL = {
            new Link("Ko-fi", "One-time or monthly. No account needed.",
                    "https://ko-fi.com/k1monfared"),
            new Link("GitHub Sponsors", "One-time or recurring, through GitHub.",
                    "https://github.com/sponsors/k1monfared"),
            new Link("Patreon", "Ongoing monthly support.",
                    "https://www.patreon.com/cw/k1monfared"),
    };

    private SupportLinks() {}
}
