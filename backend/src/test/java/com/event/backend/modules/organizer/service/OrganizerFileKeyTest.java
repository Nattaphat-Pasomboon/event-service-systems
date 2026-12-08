package com.event.backend.modules.organizer.service;

import com.event.backend.common.storage.DocumentFileType;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrganizerFileKeyTest {

    private final UUID owner = UUID.randomUUID();

    @Test
    void createdKeyBelongsOnlyToItsOwner() {
        String key = OrganizerFileKey.create(owner, DocumentFileType.PNG);

        assertThat(key).startsWith("organizer/" + owner + "/").endsWith(".png");
        assertThat(OrganizerFileKey.isOwnedBy(key, owner)).isTrue();
        assertThat(OrganizerFileKey.isOwnedBy(key, UUID.randomUUID())).isFalse();
    }

    @Test
    void onlyKeyMadeByTheSystemCountsAsGenerated() {
        assertThat(OrganizerFileKey.isGenerated(OrganizerFileKey.create(owner, DocumentFileType.JPG))).isTrue();
        assertThat(OrganizerFileKey.isGenerated("organizer/mock/id-card.pdf")).isFalse();
    }

    @Test
    void keyThatEscapesTheOwnerFolderIsRejected() {
        String other = OrganizerFileKey.create(UUID.randomUUID(), DocumentFileType.PDF);

        assertThat(OrganizerFileKey.isOwnedBy("organizer/" + owner + "/../../" + other, owner)).isFalse();
        assertThat(OrganizerFileKey.isOwnedBy("organizer/" + owner + "/id-card.pdf", owner)).isFalse();
    }
}
