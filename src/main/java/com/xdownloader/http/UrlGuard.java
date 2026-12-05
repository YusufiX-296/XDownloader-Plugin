package com.xdownloader.http;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Rejects anything that is not a public http(s) target.
 *
 * <p>Without this a crafted {@code /xd link} could make the server fetch its own
 * loopback services or a cloud metadata endpoint. Downloads fail closed: a host
 * that cannot be resolved or lands on a private range is never connected to.
 */
public final class UrlGuard {
    private UrlGuard() {
    }

    public static URI requireSafe(String raw, boolean allowPrivateHosts) throws IOException {
        if (raw == null || raw.isBlank()) {
            throw new IOException("Empty URL");
        }
        URI uri;
        try {
            uri = new URI(raw.trim());
        } catch (URISyntaxException failure) {
            throw new IOException("Malformed URL", failure);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IOException("Only http and https URLs are supported");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IOException("URL has no host");
        }
        if (allowPrivateHosts) {
            return uri;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.equals("localhost") || normalized.endsWith(".localhost") || normalized.endsWith(".local")) {
            throw new IOException("Blocked host: " + host);
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException failure) {
            throw new IOException("Cannot resolve host: " + host, failure);
        }
        for (InetAddress address : addresses) {
            if (isBlocked(address)) {
                throw new IOException("Blocked private address: " + host);
            }
        }
        return uri;
    }

    private static boolean isBlocked(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        return raw.length == 16 && (raw[0] & 0xFE) == 0xFC;
    }
}
