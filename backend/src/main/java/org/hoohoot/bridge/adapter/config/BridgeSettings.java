package org.hoohoot.bridge.adapter.config;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.hoohoot.bridge.domain.LidarrSelection;

public record BridgeSettings(
        URI publicUrl,
        URI apiUrl,
        List<Network> trustedProxies,
        String devUser,
        String lidarrUrl,
        String lidarrApiKey,
        String lidarrPublicUrl,
        LidarrSelection lidarrSelection,
        String navidromeUrl,
        String navidromeUserHeader,
        String musicbrainzContact) {

    private static final String DEFAULT_USER_HEADER = "x-authentik-username";
    private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    public static boolean isSafeId(String id) {
        return id != null && SAFE_ID.matcher(id).matches();
    }

    public static BridgeSettings read(Function<String, Optional<String>> lookup, String listenHost) {
        Reader reader = new Reader(lookup);
        URI publicUrl = reader.url("bridge.public-url").map(URI::create).orElse(null);
        URI apiUrl = reader.optionalUrl("bridge.api-url").map(URI::create).orElse(null);
        String devUser = reader.optional("bridge.dev-user").orElse(null);
        if (devUser != null && (!isSafeId(devUser) || !isLoopback(listenHost))) {
            reader.invalid("bridge.dev-user");
        }
        List<Network> proxies = reader.networks("bridge.trusted-proxies", devUser == null);
        String lidarrUrl = reader.url("lidarr.url").orElse(null);
        String apiKey = reader.required("lidarr.api-key").orElse(null);
        String lidarrPublicUrl = reader.url("lidarr.public-url").orElse(null);
        String rootFolder = reader.required("lidarr.root-folder").orElse(null);
        String quality = reader.required("lidarr.quality-profile").orElse(null);
        String metadata = reader.required("lidarr.metadata-profile").orElse(null);
        String navidromeUrl = reader.url("navidrome.url").orElse(null);
        String userHeader = reader.optional("navidrome.user-header").orElse(DEFAULT_USER_HEADER);
        if (!HEADER_NAME.matcher(userHeader).matches()) {
            reader.invalid("navidrome.user-header");
        }
        String contact = reader.required("musicbrainz.contact").orElse(null);
        reader.verify();
        return new BridgeSettings(publicUrl, apiUrl, proxies, devUser, lidarrUrl, apiKey, lidarrPublicUrl,
                new LidarrSelection(rootFolder, quality, metadata), navidromeUrl, userHeader, contact);
    }

    public boolean trusts(InetAddress peer) {
        return trustedProxies.stream().anyMatch(network -> network.contains(peer));
    }

    @Override
    public String toString() {
        return "BridgeSettings[publicUrl=" + publicUrl + "]";
    }

    private static boolean isLoopback(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        try {
            return InetAddress.getByName(host).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }

    public record Network(InetAddress address, int prefix) {

        static Network parse(String text) {
            int slash = text.indexOf('/');
            InetAddress address = InetAddress.ofLiteral(slash < 0 ? text : text.substring(0, slash));
            int bits = address.getAddress().length * 8;
            int prefix = slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1));
            if (prefix < 0 || prefix > bits) {
                throw new IllegalArgumentException("Invalid network");
            }
            return new Network(address, prefix);
        }

        boolean contains(InetAddress peer) {
            byte[] own = address.getAddress();
            byte[] other = peer.getAddress();
            if (own.length != other.length) {
                return false;
            }
            int whole = prefix / 8;
            if (!Arrays.equals(own, 0, whole, other, 0, whole)) {
                return false;
            }
            int rest = prefix % 8;
            return rest == 0 || ((own[whole] ^ other[whole]) & (0xff << (8 - rest)) & 0xff) == 0;
        }
    }

    private static final class Reader {

        private final Function<String, Optional<String>> lookup;
        private final List<String> missing = new ArrayList<>();
        private final List<String> invalid = new ArrayList<>();

        Reader(Function<String, Optional<String>> lookup) {
            this.lookup = lookup;
        }

        Optional<String> optional(String name) {
            return lookup.apply(name).map(String::strip).filter(value -> !value.isEmpty());
        }

        Optional<String> required(String name) {
            Optional<String> value = optional(name);
            if (value.isEmpty()) {
                missing.add(variable(name));
            }
            return value;
        }

        void invalid(String name) {
            invalid.add(variable(name));
        }

        Optional<String> url(String name) {
            return checked(name, required(name));
        }

        Optional<String> optionalUrl(String name) {
            return checked(name, optional(name));
        }

        private Optional<String> checked(String name, Optional<String> value) {
            if (value.isPresent() && !isHttp(value.get())) {
                invalid(name);
                return Optional.empty();
            }
            return value;
        }

        List<Network> networks(String name, boolean needed) {
            Optional<String> value = needed ? required(name) : optional(name);
            try {
                List<Network> networks = value.stream()
                        .flatMap(text -> Arrays.stream(text.split(",")))
                        .map(String::strip)
                        .filter(part -> !part.isEmpty())
                        .map(Network::parse)
                        .toList();
                if (value.isPresent() && networks.isEmpty()) {
                    invalid(name);
                }
                return networks;
            } catch (IllegalArgumentException e) {
                invalid(name);
                return List.of();
            }
        }

        void verify() {
            List<String> problems = new ArrayList<>();
            if (!missing.isEmpty()) {
                problems.add("Set these variables: " + String.join(", ", missing) + ".");
            }
            if (!invalid.isEmpty()) {
                problems.add("Fix these variables: " + String.join(", ", invalid) + ".");
            }
            if (!problems.isEmpty()) {
                throw new IllegalStateException(String.join(" ", problems));
            }
        }

        private static boolean isHttp(String value) {
            try {
                URI url = URI.create(value);
                return url.getHost() != null
                        && ("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }

        private static String variable(String name) {
            return name.replace('.', '_').replace('-', '_').toUpperCase(java.util.Locale.ROOT);
        }
    }
}
