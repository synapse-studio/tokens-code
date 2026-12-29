package studio.synapse.tokenscode;

import java.net.URI;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only accept one explicit computer. Never forward a device or host credential on redirect. */
final class Pair {
    private static final Pattern IP = Pattern.compile("(?:10|192\\.168|172\\.(?:1[6-9]|2[0-9]|3[01]))\\..+");
    final String origin;
    final String link;
    final boolean local;

    private Pair(String address, String credential) {
        URI u = URI.create(address);
        String host = u.getHost();
        int port = u.getPort();
        require(host != null && host.matches("[a-zA-Z0-9.-]+") && host.contains(".")
                && !host.endsWith(".") && !host.contains("..")
                && port != 0 && port <= 65535 && u.getRawUserInfo() == null
                && u.getRawAuthority().equals(host + (port == -1 ? "" : ":" + port))
                && u.getRawQuery() == null && u.getRawFragment() == null
                && ("".equals(u.getPath()) || "/".equals(u.getRawPath())));
        local = "http".equals(u.getScheme());
        require("https".equals(u.getScheme()) || (local && IP.matcher(host).matches()
                && host.matches("[0-9]+(\\.[0-9]+){3}")));
        if (host.matches("[0-9.]+")) {
            require(host.matches("[0-9]+(\\.[0-9]+){3}"));
            for (String part : host.split("\\.")) {
                int value = Integer.parseInt(part);
                require(value < 256 && part.equals(Integer.toString(value)));
            }
        }
        require(credential == null || credential.matches("[a-zA-Z0-9._~-]{4,512}"));
        origin = u.getScheme() + "://" + host.toLowerCase(Locale.ROOT)
                + (port == -1 || (local ? port == 80 : port == 443) ? "" : ":" + port);
        link = origin + (credential == null ? "/" : "/pair#token=" + credential);
    }

    static Pair parse(String input, String password) throws Exception {
        require(input.length() <= 4096);
        String value = input.trim();
        String prefix = "t3code://pair?pairingUrl=";
        if (value.startsWith(prefix)) value = URLDecoder.decode(value.substring(prefix.length()), "UTF-8");
        if (!password.isEmpty()) return new Pair(value, password.trim());
        URI u = URI.create(value);
        require("/pair".equals(u.getRawPath()) && u.getRawQuery() == null
                && u.getRawFragment() != null && u.getRawFragment().startsWith("token="));
        return new Pair(u.getScheme() + "://" + u.getRawAuthority(), u.getRawFragment().substring(6));
    }

    static Pair saved(String origin) { return new Pair(origin, null); }

    boolean allows(String url) {
        return url.startsWith(origin + "/") && !url.contains("\\") && url.indexOf('\n') < 0;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid pairing address");
    }
}
