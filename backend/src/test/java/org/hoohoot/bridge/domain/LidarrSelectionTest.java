package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LidarrSelectionTest {

    private static final LidarrOptions OPTIONS = new LidarrOptions(
            List.of(new LidarrRootFolder(1, "Other", "/other/", true, null),
                    new LidarrRootFolder(2, "Music", "/media/Music/", true, null)),
            List.of(new LidarrQualityProfile(1, "Standard"), new LidarrQualityProfile(2, "Lossless")),
            List.of(LidarrFixtures.metadataProfile(1, "Own"), LidarrFixtures.metadataProfile(3, "Chosen")));

    @ParameterizedTest
    @ValueSource(strings = {"Music", "/media/Music"})
    void offersOnlyTheConfiguredChoices(String rootFolder) {
        LidarrOptions offered = new LidarrSelection(rootFolder, "Lossless", "Chosen").narrow(OPTIONS);

        assertEquals(List.of(2), offered.rootFolders().stream().map(LidarrRootFolder::id).toList());
        assertEquals(List.of(2), offered.qualityProfiles().stream().map(LidarrQualityProfile::id).toList());
        assertEquals(List.of(3), offered.metadataProfiles().stream().map(LidarrMetadataProfile::id).toList());
    }

    @Test
    void namesAChoiceThatLidarrDoesNotHave() {
        LidarrSelection selection = new LidarrSelection("Music", "Absent", "Chosen");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> selection.narrow(OPTIONS));

        assertEquals("Lidarr has no quality profile named Absent. Check the server settings.", error.getMessage());
    }
}
