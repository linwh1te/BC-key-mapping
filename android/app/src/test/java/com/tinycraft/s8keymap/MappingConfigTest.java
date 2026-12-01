package com.tinycraft.s8keymap;

import org.junit.Test;
import static org.junit.Assert.*;

public class MappingConfigTest {
    private static MappingConfig baseline() { return MappingConfig.parse("v1;58,d,1,29;1,s,58;15,d,15,56"); }
    @Test public void defaultsAndEmptyAreCanonical() {
        assertEquals("v1;1,s,58;15,d,15,56;58,d,1,29", baseline().serialize());
        assertEquals("v1", MappingConfig.parse("v1").serialize());
        assertEquals(3, baseline().size());
    }
    @Test public void bundledDefaultFileMatchesVerifiedBaseline() throws Exception {
        String path=System.getProperty("s8.defaultJson");
        assertNotNull(path);
        String json=java.nio.file.Files.readString(java.nio.file.Path.of(path));
        assertEquals(baseline().serialize(),MappingStore.fromJson(json).serialize());
    }
    @Test public void editsPreserveOtherRulesAndCanRemove() {
        MappingConfig base=baseline();
        MappingConfig changed=base.with(MappingConfig.Rule.single(30,48));
        assertEquals(3,base.size()); assertEquals(4,changed.size());
        assertEquals(48,changed.get(30).tap); assertNull(changed.without(30).get(30));
        assertEquals(base.serialize(),changed.without(30).serialize());
    }
    @Test public void nativeProtocolRejectsMalformedOrConflictingRules() {
        String[] invalid={"", "v2", "v1;", "v1;1,s,2;1,d,3,29", "v1;0,s,1", "v1;1,s,768", "v1;1,d,2,30", "v1;1,s,02", "v1;1,s,2\n", "v1;1,x,2"};
        for (String text : invalid) {
            try { MappingConfig.parse(text); fail("accepted: " + text); }
            catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void jsonUsesNamesAndRoundTrips() {
        MappingConfig source=baseline().with(MappingConfig.Rule.single(30,48)).with(MappingConfig.Rule.single(500,122));
        String json=MappingStore.toJson(source);
        assertTrue(json.contains("KEY_CAPSLOCK"));
        assertTrue(json.contains("KEY_LEFTCTRL"));
        assertTrue(json.contains("KEY_CODE_500"));
        assertEquals(source.serialize(),MappingStore.fromJson(json).serialize());
        assertEquals("v1;30,s,48",MappingStore.fromJson("{\"version\":1,\"rules\":[{\"from\":30,\"type\":\"key\",\"to\":\"KEY_B\"}]}").serialize());
    }
    @Test public void invalidJsonDoesNotProduceConfiguration() {
        String[] invalid={
            "not json", "{\"version\":1,\"rules\":[]} trailing", "{\"version\":2,\"rules\":[]}", "{\"version\":1,\"rules\":[],\"extra\":1}",
            "{\"version\":1,\"rules\":[{\"from\":\"KEY_CAPSLOCK\",\"type\":\"tap_hold\",\"tap\":\"KEY_ESC\",\"hold\":\"KEY_A\"}]}",
            "{\"version\":1,\"rules\":[{\"from\":1,\"type\":\"key\",\"to\":2},{\"from\":1,\"type\":\"key\",\"to\":3}]}",
            "{\"version\":1,\"rules\":[{\"from\":1.5,\"type\":\"key\",\"to\":2}]}",
            "{\"version\":1,\"rules\":[{\"from\":\"KEY_NOT_A_KEY\",\"type\":\"key\",\"to\":2}]}"
        };
        for (String text : invalid) {
            try { MappingStore.fromJson(text); fail("accepted: " + text); }
            catch (IllegalArgumentException expected) { }
        }
    }
}
