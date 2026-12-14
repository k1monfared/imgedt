package com.imgedt.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SupportLinksTest {

    @Test
    public void theThreeWaysToSupport() {
        assertEquals(3, SupportLinks.ALL.length);
        assertEquals("https://ko-fi.com/k1monfared", SupportLinks.ALL[0].url);
        assertEquals("https://github.com/sponsors/k1monfared", SupportLinks.ALL[1].url);
        assertEquals("https://www.patreon.com/cw/k1monfared", SupportLinks.ALL[2].url);
    }
}
