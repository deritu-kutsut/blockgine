package dev.deritu.blockgine.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Each text is one that a log or a level may have, and none may say who it was. */
class ScrubberTest {
    private static final String SECRET = "0123456789ABCDEFGHJKMNPQRS";
    private final Scrubber scrubber = new Scrubber().folder(Path.of("/games/of maria/.minecraft"), "<minecraft>").names(List.of("Maria Lopez", "Al", "J\u00f6rg99", "n.a[me", "PC-SALON")).key(SECRET).key("play.house.example");

    private void gone(String text, String... parts) {
        for (String each : List.of(text, "x " + text + " y", "\"" + text + "\"", "(" + text + ")", "Caused by: java.io.IOException: " + text)) {
            String clean = scrubber.clean(each, 2000).toLowerCase(Locale.ROOT);
            for (String part : parts) assertFalse(clean.contains(part.toLowerCase(Locale.ROOT)), each + " -> " + clean);
        }
    }

    @Test
    void namesAreTakenOut() {
        gone("Maria Lopez", "maria", "lopez");
        gone("MARIA LOPEZ left", "maria");
        gone("file:/x/Maria%20Lopez.json", "maria");
        gone("SkinOfJ\u00d6RG99Here", "rg99");
        gone("Jo\u0308rg99", "rg99");
        gone("Ma\u200bria Lo\u202epez", "maria", "lopez");
        gone("Maria\nLopez", "maria", "lopez");
        gone("n.a[me", "n.a[me");
        gone("on PC-SALON", "salon");
        assertEquals("<name> fell, also all", scrubber.clean("Al fell, also all", 100), "a short one is not taken out of other words");
    }

    @Test
    void foldersAreTakenOut() {
        gone("C:\\Users\\Pepe Perez\\AppData\\x.json", "pepe", "perez", "appdata");
        gone("C:\\\\Users\\\\Pepe\\\\x.json", "pepe");
        gone("c:/users/pepe", "pepe");
        gone("D:\\Juegos de Pepe\\mods\\a.jar", "pepe");
        gone("file:///C:/Users/Pepe%20P/a.txt", "pepe");
        gone("\\\\PEPE-NAS\\casa\\a.txt", "pepe", "casa");
        gone("/home/pepe/.minecraft/a", "pepe");
        gone("/home/pepe", "pepe");
        gone("/Users/pepe/Library/Application Support/minecraft", "pepe");
        gone("/mnt/pepe/disk/a.txt", "pepe");
        gone("/var/home/pepe/a", "pepe");
        gone("~/pepe/secret/a", "pepe");
        assertTrue(scrubber.clean("in /games/of maria/.minecraft/blockgine/x.json", 200).contains("<minecraft>/blockgine/x.json"));
        assertTrue(scrubber.clean("in \\games\\of maria\\.minecraft\\blockgine", 200).contains("<minecraft>"));
        assertEquals("<folder>/x.json", new Scrubber().folder(Path.of("/data/some body"), Scrubber.FOLDER).clean("/data/some body/diary of love/x.json", 100));
        gone("/games/of%20maria/.minecraft/a", "maria");
    }

    @Test
    void addressesAndKeysAreTakenOut() {
        gone("192.168.1.20:7777", "192.168", "7777");
        gone("/203.0.113.9", "203.0");
        gone("1.2.3.4", "1.2.3.4");
        gone("::1", "::1");
        gone("fe80::1ff:fe23:4567:890a%eth0", "fe80", "890a", "eth0");
        gone("[2001:db8::1]:7777", "2001", "db8", "7777");
        gone("::ffff:10.0.0.7", "10.0.0.7");
        gone("2001:0db8:85a3:0000:0000:8a2e:0370:7334", "85a3", "7334");
        gone("pepe.dyndns.org:7777", "pepe");
        gone("salon-pc:7777", "salon-pc");
        gone("play.house.example", "house");
        gone("play.house.example:40123/" + SECRET, "house", "40123");
        gone("192.168.1.20:7777/" + SECRET, SECRET, "192");
        gone(SECRET.toLowerCase(Locale.ROOT), SECRET);
        gone("ZZZZ23456789ABCDEFGHJKMNPQ", "ZZZZ2345");
        gone("d41d8cd98f00b204e9800998ecf8427e", "d41d8cd9");
        gone("069a79f4-44e9-4726-a5be-fca90e38aaf5", "069a79f4");
        gone("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0", "eyJhbGci");
        gone("pepe.p+x@mail.example.com", "pepe", "mail.example");
    }

    @Test
    void whatHelpsStays() {
        assertEquals("java.lang.UnsupportedOperationException at DepthsApp.java:2688", scrubber.clean("java.lang.UnsupportedOperationException at DepthsApp.java:2688", 200));
        assertEquals("The level needs at least 1 door: 3.5 of 10 (12:30:05)", scrubber.clean("The level needs at least 1 door: 3.5 of 10 (12:30:05)", 200));
        assertEquals("NVIDIA 610.47.0.0, Vulkan 1.4.312", scrubber.version("NVIDIA 610.47.0.0, Vulkan 1.4.312", 200), "a version is no address");
        assertEquals("<name> 1.0", scrubber.version("Maria Lopez 1.0", 200));
    }

    @Test
    void aTextOfAnySizeIsShortAndOneLine() {
        String clean = scrubber.clean("a\r\nReport of somebody\u2028b\u0000c" + " x".repeat(300_000), 300);
        assertTrue(clean.length() <= 300 && clean.codePoints().noneMatch(c -> c < 32 || c == 0x2028), clean);
        // A name in two at the place where the text is cut would not be found.
        for (int i = 3560; i < 3620; i++) assertFalse(scrubber.clean(".".repeat(i) + "Maria Lopez", 9000).contains("Mari"), "" + i);
        for (String bad : List.of("/a".repeat(5000), "C:\\".repeat(3000), ":".repeat(8000), "a.".repeat(4000), "a:".repeat(4000), "\\\\".repeat(4000), "@".repeat(8000), "/users".repeat(1400), "C:/ /".repeat(1600), "a@a".repeat(2600), "1.".repeat(4000), "a-".repeat(4000))) {
            // What it works, not what it waits for the other programs.
            long before = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
            scrubber.clean(bad, 300);
            assertTrue(ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - before < 2_000_000_000L, "too slow: " + bad.substring(0, 6));
        }
        assertEquals("null", scrubber.clean(null, 10));
        new Scrubber().name(null).name(" ").key(null).key("").folder(null, "").clean("a", 5);
    }
}
