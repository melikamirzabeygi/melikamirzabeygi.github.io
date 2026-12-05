import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/**
 * Builds pages that Google can read for every published article, and rebuilds sitemap.xml.
 *   - blog/index.html            list of articles
 *   - blog/<slug>/index.html     one page per published article (Persian text)
 *   - sitemap.xml                home, services, blog and every article
 * Run from the site folder:  java SeoBuilder.java
 * (MAKE-UPLOAD-FOLDER.bat runs it automatically.)
 */
public class SeoBuilder {
    static final String BASE = "https://melikamirzabeygi.github.io";
    static final String NAME = "ملیکا میرزابیکی";
    static Path root;
    static String headTpl, footTpl;
    static final List<String[]> urls = new ArrayList<>(); // [path, lastmod, priority]

    public static void main(String[] args) throws Exception {
        root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        headTpl = read(root.resolve("content/templates/page-head.html"));
        footTpl = read(root.resolve("content/templates/page-foot.html"));
        Object parsed = new Json(read(root.resolve("content/posts.json"))).parse();
        List<Map<String, Object>> posts = new ArrayList<>();
        if (parsed instanceof List) for (Object o : (List<?>) parsed) if (o instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> p = (Map<String, Object>) o;
            String slug = str(p.get("slug"));
            if (Boolean.FALSE.equals(p.get("published")) || slug.isEmpty() || !slug.matches("[A-Za-z0-9\\-_]+") || fa(p, "title").isEmpty()) continue;
            posts.add(p);
        }

        String h1 = lastmod(root.resolve("content/site.json")), h2 = lastmod(root.resolve("index.html"));
        urls.add(new String[]{"/", h1.compareTo(h2) > 0 ? h1 : h2, "1.0"});
        Path svc = root.resolve("services");
        if (Files.isDirectory(svc)) {
            urls.add(new String[]{"/services/", lastmod(svc.resolve("index.html")), "0.9"});
            try (Stream<Path> s = Files.list(svc)) {
                for (Path d : s.filter(Files::isDirectory).sorted().collect(Collectors.toList()))
                    if (Files.exists(d.resolve("index.html")))
                        urls.add(new String[]{"/services/" + d.getFileName() + "/", lastmod(d.resolve("index.html")), "0.9"});
            }
        }

        // remove pages of articles that were deleted or unpublished
        Path blog = root.resolve("blog");
        Set<String> keep = posts.stream().map(p -> str(p.get("slug"))).collect(Collectors.toSet());
        if (Files.isDirectory(blog)) try (Stream<Path> s = Files.list(blog)) {
            for (Path d : s.filter(Files::isDirectory).collect(Collectors.toList()))
                if (!keep.contains(d.getFileName().toString())) { Files.deleteIfExists(d.resolve("index.html")); try { Files.delete(d); } catch (IOException ignored) {} }
        }

        StringBuilder cards = new StringBuilder();
        for (Map<String, Object> p : posts) {
            String slug = str(p.get("slug")), path = "/blog/" + slug + "/";
            String title = fa(p, "title"), sum = fa(p, "summary"), cat = fa(p, "cat"), date = fa(p, "date");
            String cover = str(p.get("cover"));
            String desc = sum.isEmpty() ? plain(fa(p, "body"), 155) : sum;
            String ld = "{\"@context\":\"https://schema.org\",\"@graph\":[" +
                "{\"@type\":\"BlogPosting\",\"headline\":" + js(title) + ",\"description\":" + js(desc) + ",\"inLanguage\":\"fa\",\"url\":" + js(BASE + path) +
                ",\"mainEntityOfPage\":" + js(BASE + path) + (cover.isEmpty() ? "" : ",\"image\":" + js(BASE + img(cover))) +
                ",\"author\":{\"@type\":\"Person\",\"name\":" + js(NAME) + ",\"url\":" + js(BASE + "/") + "}}," +
                "{\"@type\":\"BreadcrumbList\",\"itemListElement\":[{\"@type\":\"ListItem\",\"position\":1,\"name\":\"خانه\",\"item\":" + js(BASE + "/") +
                "},{\"@type\":\"ListItem\",\"position\":2,\"name\":\"مطالب آموزشی\",\"item\":" + js(BASE + "/blog/") +
                "},{\"@type\":\"ListItem\",\"position\":3,\"name\":" + js(title) + ",\"item\":" + js(BASE + path) + "}]}" + faqLd(fa(p, "body")) + "]}";
            String meta = String.join(" · ", Stream.of(cat, date).filter(x -> !x.isEmpty()).collect(Collectors.toList()));
            String body = "<section class=\"hero-band\"><div class=\"in article\">\n" +
                "<div class=\"crumbs\"><a href=\"/\">خانه</a><span>›</span><a href=\"/blog/\">مطالب آموزشی</a><span>›</span>" + esc(cat.isEmpty() ? "مطلب" : cat) + "</div>\n" +
                "<h1>" + esc(title) + "</h1>\n" + (sum.isEmpty() ? "" : "<p class=\"lead\">" + esc(sum) + "</p>\n") + "</div></section>\n" +
                "<main class=\"pg\"><article class=\"card article\">\n" +
                (meta.isEmpty() ? "" : "<p class=\"post-meta\">" + esc(meta) + " · نوشتهٔ " + NAME + "</p>\n") +
                (cover.isEmpty() ? "" : "<img src=\"" + esc(img(cover)) + "\" alt=\"" + esc(title) + "\">\n") +
                "<div class=\"prose\">\n" + Md.render(fa(p, "body")) + "\n</div></article>\n" +
                "<div class=\"cta-band\"><p>برای پروژه یا پرسش خود از من مشاوره بگیرید.</p><a class=\"btn light\" href=\"/#consult\">رزرو مشاوره</a></div>\n" +
                "<section class=\"card\" style=\"margin-top:20px\"><h2>خدمات</h2><ul class=\"links\"><li><a href=\"/services/\">همهٔ خدمات</a></li><li><a href=\"/blog/\">مطالب آموزشی دیگر</a></li></ul></section>\n" +
                "</main>\n";
            Path f = blog.resolve(slug).resolve("index.html");
            write(f, page((title + " | " + NAME).length() <= 60 ? title + " | " + NAME : title, desc, path, ld, body));
            urls.add(new String[]{path, lastmod(f), "0.7"});
            cards.append("<a href=\"").append(path).append("\"><b>").append(esc(title)).append("</b><span>").append(esc(desc))
                 .append("</span><i>").append(esc(meta.isEmpty() ? "خواندن" : meta)).append(" ← خواندن</i></a>");
        }

        String ldIndex = "{\"@context\":\"https://schema.org\",\"@type\":\"Blog\",\"name\":\"مطالب آموزشی " + NAME + "\",\"url\":" + js(BASE + "/blog/") + ",\"inLanguage\":\"fa\"}";
        String index = "<section class=\"hero-band\"><div class=\"in\">\n<div class=\"crumbs\"><a href=\"/\">خانه</a><span>›</span>مطالب آموزشی</div>\n" +
            "<h1>مطالب آموزشی تحلیل آماری، مقاله‌نویسی و پژوهش</h1>\n<p class=\"lead\">راهنماهای کاربردی دربارهٔ آماده‌سازی داده، تحلیل آماری، نگارش مقاله و پروپوزال.</p>\n</div></section>\n" +
            "<main class=\"pg\">" + (posts.isEmpty() ? "<p class=\"card\">هنوز مطلبی منتشر نشده است.</p>" : "<div class=\"svc-list\">" + cards + "</div>") + "</main>\n";
        Path bi = blog.resolve("index.html");
        write(bi, page("مطالب آموزشی تحلیل آماری و مقاله‌نویسی | " + NAME,
            "مطالب آموزشی ملیکا میرزابیکی: انتخاب آزمون آماری، آماده‌سازی داده، تحلیل آماری با SPSS، نگارش مقاله علمی و پروپوزال پایان‌نامه، با مثال و چک‌لیست.", "/blog/", ldIndex, index));
        urls.add(new String[]{"/blog/", lastmod(bi), "0.8"});

        StringBuilder sm = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        for (String[] u : urls) sm.append("  <url><loc>").append(BASE).append(u[0]).append("</loc><lastmod>").append(u[1]).append("</lastmod><priority>").append(u[2]).append("</priority></url>\n");
        sm.append("</urlset>\n");
        write(root.resolve("sitemap.xml"), sm.toString());
        System.out.println("  Articles: " + posts.size() + "   Pages in sitemap: " + urls.size());
    }


    /** FAQPage schema from a "## پرسش‌های رایج" section whose questions are "### ..." headings */
    static String faqLd(String md) {
        String[] lines = md.replace("\r\n", "\n").split("\n");
        boolean in = false; String q = null; StringBuilder a = new StringBuilder(); List<String> items = new ArrayList<>();
        for (String l : lines) {
            if (l.startsWith("## ")) {
                if (in && q != null && a.length() > 0) items.add(faqItem(q, a.toString()));
                q = null; a.setLength(0);
                in = l.contains("پرسش") && (l.contains("رایج") || l.contains("متداول"));
                continue;
            }
            if (!in) continue;
            if (l.startsWith("### ")) { if (q != null && a.length() > 0) items.add(faqItem(q, a.toString())); q = l.substring(4).trim(); a.setLength(0); }
            else if (q != null && !l.trim().isEmpty()) { if (a.length() > 0) a.append(' '); a.append(l.trim()); }
        }
        if (in && q != null && a.length() > 0) items.add(faqItem(q, a.toString()));
        return items.isEmpty() ? "" : ",{\"@type\":\"FAQPage\",\"mainEntity\":[" + String.join(",", items) + "]}";
    }
    static String faqItem(String q, String a) {
        String t = a.replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1").replaceAll("[*`]", "").trim();
        return "{\"@type\":\"Question\",\"name\":" + js(q) + ",\"acceptedAnswer\":{\"@type\":\"Answer\",\"text\":" + js(t) + "}}";
    }

    static String page(String title, String desc, String path, String ld, String body) {
        return headTpl.replace("{TITLE}", esc(title)).replace("{DESC}", esc(desc)).replace("{PATH}", path).replace("{LD}", ld.replace("</", "<\\/")) + body + footTpl;
    }
    static String read(Path p) throws IOException { return new String(Files.readAllBytes(p), StandardCharsets.UTF_8); }
    /** writes only when the content changed, so the date in the sitemap stays meaningful */
    static void write(Path p, String s) throws IOException {
        Files.createDirectories(p.getParent());
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (Files.exists(p) && Arrays.equals(Files.readAllBytes(p), b)) return;
        Files.write(p, b);
    }
    static String lastmod(Path p) {
        try { return Instant.ofEpochMilli(Files.getLastModifiedTime(p).toMillis()).atZone(ZoneOffset.UTC).toLocalDate().toString(); }
        catch (IOException e) { return java.time.LocalDate.now().toString(); }
    }
    static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
    @SuppressWarnings("unchecked")
    static String fa(Map<String, Object> p, String k) { Object o = p.get(k); return o instanceof Map ? str(((Map<String, Object>) o).get("fa")) : str(o); }
    static String img(String src) { return src.startsWith("http") || src.startsWith("/") ? src : (src.contains("/") ? "/" + src : "/assets/img/" + src); }
    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    static String js(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
    static String plain(String md, int n) {
        String t = md.replaceAll("[#*`>\\[\\]()!]", " ").replaceAll("\\s+", " ").trim();
        return t.length() > n ? t.substring(0, n) + "…" : t;
    }

    /** Same Markdown rules as js/md.js */
    static final class Md {
        static String safeUrl(String u) {
            u = u.trim();
            if (u.matches("(?i)^(https?:|mailto:).*") || u.matches("^[#./].*") || u.matches("(?i)^[\\w\\-]+(/[\\w\\-.]+)*\\.(jpg|jpeg|png|webp|gif|pdf|html)$")) return u;
            return "#";
        }
        static String inline(String s) {
            List<String> codes = new ArrayList<>();
            Matcher m = Pattern.compile("`([^`]+)`").matcher(s); StringBuffer sb = new StringBuffer();
            while (m.find()) { codes.add(m.group(1)); m.appendReplacement(sb, "\u0000" + (codes.size() - 1) + "\u0000"); }
            m.appendTail(sb); s = esc(sb.toString());
            m = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)").matcher(s); sb = new StringBuffer();
            while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement("<img src=\"" + esc(safeUrl(img(m.group(2)))) + "\" alt=\"" + m.group(1) + "\" loading=\"lazy\">"));
            m.appendTail(sb); s = sb.toString();
            m = Pattern.compile("\\[([^\\]]+)\\]\\(([^)\\s]+)\\)").matcher(s); sb = new StringBuffer();
            while (m.find()) {
                String u = safeUrl(m.group(2));
                m.appendReplacement(sb, Matcher.quoteReplacement("<a href=\"" + esc(u) + "\"" + (u.matches("(?i)^https?:.*") ? " target=\"_blank\" rel=\"noopener\"" : "") + ">" + m.group(1) + "</a>"));
            }
            m.appendTail(sb); s = sb.toString();
            s = s.replaceAll("\\*\\*([^*]+)\\*\\*", "<strong>$1</strong>").replaceAll("(^|[^*])\\*([^*\\s][^*]*)\\*", "$1<em>$2</em>");
            m = Pattern.compile("\u0000(\\d+)\u0000").matcher(s); sb = new StringBuffer();
            while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement("<code>" + esc(codes.get(Integer.parseInt(m.group(1)))) + "</code>"));
            m.appendTail(sb);
            return sb.toString();
        }
        static String render(String src) {
            String[] lines = src.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            List<String> out = new ArrayList<>(); int i = 0;
            Pattern ul = Pattern.compile("^\\s*([-*•])\\s+"), ol = Pattern.compile("^\\s*[\\d۰-۹]+[.)]\\s+");
            Pattern stop = Pattern.compile("^(#{1,3}\\s|```|>|\\s*[-*•]\\s+|\\s*[\\d۰-۹]+[.)]\\s+|\\s*-{3,}\\s*$).*");
            while (i < lines.length) {
                String l = lines[i];
                if (l.startsWith("```")) {
                    StringBuilder c = new StringBuilder(); i++;
                    while (i < lines.length && !lines[i].startsWith("```")) { if (c.length() > 0) c.append('\n'); c.append(lines[i++]); }
                    i++; out.add("<pre dir=\"ltr\"><code>" + esc(c.toString()) + "</code></pre>"); continue;
                }
                Matcher h = Pattern.compile("^(#{1,3})\\s+(.*)$").matcher(l);
                if (h.matches()) { int n = h.group(1).length() + 1; out.add("<h" + n + ">" + inline(h.group(2)) + "</h" + n + ">"); i++; continue; }
                if (l.matches("^\\s*(-{3,}|\\*{3,})\\s*$")) { out.add("<hr>"); i++; continue; }
                if (l.matches("^>\\s?.*")) {
                    List<String> q = new ArrayList<>();
                    while (i < lines.length && lines[i].matches("^>\\s?.*")) q.add(lines[i++].replaceFirst("^>\\s?", ""));
                    out.add("<blockquote>" + inline(String.join(" ", q)) + "</blockquote>"); continue;
                }
                if (ul.matcher(l).find() || ol.matcher(l).find()) {
                    boolean ordered = !ul.matcher(l).find(); Pattern re = ordered ? ol : ul; StringBuilder items = new StringBuilder();
                    while (i < lines.length && re.matcher(lines[i]).find()) items.append("<li>").append(inline(re.matcher(lines[i++]).replaceFirst(""))).append("</li>");
                    out.add((ordered ? "<ol>" : "<ul>") + items + (ordered ? "</ol>" : "</ul>")); continue;
                }
                if (l.trim().isEmpty()) { i++; continue; }
                List<String> p = new ArrayList<>();
                while (i < lines.length && !lines[i].trim().isEmpty() && !stop.matcher(lines[i]).matches()) p.add(lines[i++]);
                if (p.isEmpty()) p.add(lines[i++]);
                out.add("<p>" + inline(String.join("\n", p)).replace("\n", "<br>") + "</p>");
            }
            return String.join("\n", out);
        }
    }

    /** Small JSON reader: objects, arrays, strings, numbers, true/false/null. */
    static final class Json {
        final String s; int i;
        Json(String s) { this.s = s.startsWith("﻿") ? s.substring(1) : s; }
        Object parse() { ws(); Object v = value(); ws(); return v; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        Object value() {
            ws(); char c = s.charAt(i);
            if (c == '{') { i++; Map<String, Object> m = new LinkedHashMap<>(); ws(); if (s.charAt(i) == '}') { i++; return m; }
                while (true) { ws(); String k = string(); ws(); i++; m.put(k, value()); ws(); char d = s.charAt(i++); if (d == '}') return m; } }
            if (c == '[') { i++; List<Object> l = new ArrayList<>(); ws(); if (s.charAt(i) == ']') { i++; return l; }
                while (true) { l.add(value()); ws(); char d = s.charAt(i++); if (d == ']') return l; } }
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i; while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            return Double.parseDouble(s.substring(st, i));
        }
        String string() {
            StringBuilder b = new StringBuilder(); i++;
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }
}
