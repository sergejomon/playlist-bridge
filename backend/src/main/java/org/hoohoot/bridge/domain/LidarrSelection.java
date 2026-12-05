package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.function.Predicate;

public record LidarrSelection(String rootFolder, String qualityProfile, String metadataProfile) {

    public LidarrOptions narrow(LidarrOptions options) {
        return new LidarrOptions(
                only(options.rootFolders(),
                        folder -> rootFolder.equals(folder.name()) || samePath(rootFolder, folder.path()),
                        "root folder", rootFolder),
                only(options.qualityProfiles(), profile -> qualityProfile.equals(profile.name()),
                        "quality profile", qualityProfile),
                only(options.metadataProfiles(), profile -> metadataProfile.equals(profile.name()),
                        "metadata profile", metadataProfile));
    }

    private static boolean samePath(String wanted, String path) {
        return path != null && trimmed(wanted).equals(trimmed(path));
    }

    private static String trimmed(String path) {
        return path.replaceAll("/+$", "");
    }

    private static <T> List<T> only(List<T> values, Predicate<T> wanted, String kind, String name) {
        List<T> found = values.stream().filter(wanted).limit(1).toList();
        if (found.isEmpty()) {
            throw new IllegalStateException(
                    "Lidarr has no " + kind + " named " + name + ". Check the server settings.");
        }
        return found;
    }
}
