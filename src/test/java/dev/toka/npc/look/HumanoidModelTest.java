package dev.toka.npc.look;

import com.google.gson.JsonParser;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HumanoidModelTest {
    @Test public void bothArmWidthsDescribeACompleteModel() {
        for (boolean slim : new boolean[]{false, true}) {
            var geometry = JsonParser.parseString(HumanoidModel.json(slim)).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            assertEquals(slim ? "geometry.humanoid.customSlim" : "geometry.humanoid.custom",
                    geometry.getAsJsonObject("description").get("identifier").getAsString());
            assertEquals(16, geometry.getAsJsonArray("bones").size());
        }
    }
}
