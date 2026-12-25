package dev.toka.npc.look;

import java.util.Locale;

/** The player model a skin is drawn on: a box per body part and one for its outer layer. */
final class HumanoidModel {
    private HumanoidModel() {}

    static String json(boolean slimArms) {
        int arm = slimArms ? 3 : 4;
        double rightArm = slimArms ? -7 : -8;
        var bones = String.join(",",
                bone("root", null, 0, 0, 0, ""),
                bone("waist", "root", 0, 12, 0, ""),
                bone("body", "waist", 0, 24, 0, cube(-4, 12, -2, 8, 12, 4, 16, 16, 0)),
                bone("jacket", "body", 0, 24, 0, cube(-4, 12, -2, 8, 12, 4, 16, 32, .25)),
                bone("head", "body", 0, 24, 0, cube(-4, 24, -4, 8, 8, 8, 0, 0, 0)),
                bone("hat", "head", 0, 24, 0, cube(-4, 24, -4, 8, 8, 8, 32, 0, .5)),
                bone("rightArm", "body", -5, 22, 0, cube(rightArm, 12, -2, arm, 12, 4, 40, 16, 0)),
                bone("rightSleeve", "rightArm", -5, 22, 0, cube(rightArm, 12, -2, arm, 12, 4, 40, 32, .25)),
                bone("rightItem", "rightArm", -6, 15, 1, ""),
                bone("leftArm", "body", 5, 22, 0, cube(4, 12, -2, arm, 12, 4, 32, 48, 0)),
                bone("leftSleeve", "leftArm", 5, 22, 0, cube(4, 12, -2, arm, 12, 4, 48, 48, .25)),
                bone("leftItem", "leftArm", 6, 15, 1, ""),
                bone("rightLeg", "root", -1.9, 12, 0, cube(-3.9, 0, -2, 4, 12, 4, 0, 16, 0)),
                bone("rightPants", "rightLeg", -1.9, 12, 0, cube(-3.9, 0, -2, 4, 12, 4, 0, 32, .25)),
                bone("leftLeg", "root", 1.9, 12, 0, cube(-.1, 0, -2, 4, 12, 4, 16, 48, 0)),
                bone("leftPants", "leftLeg", 1.9, 12, 0, cube(-.1, 0, -2, 4, 12, 4, 0, 48, .25)));
        return "{\"format_version\":\"1.12.0\",\"minecraft:geometry\":[{\"description\":{\"identifier\":\"geometry.humanoid."
                + (slimArms ? "customSlim" : "custom")
                + "\",\"texture_width\":64,\"texture_height\":64,\"visible_bounds_width\":2,\"visible_bounds_height\":3,"
                + "\"visible_bounds_offset\":[0,1.5,0]},\"bones\":[" + bones + "]}]}";
    }

    private static String bone(String name, String parent, double x, double y, double z, String cube) {
        return "{\"name\":\"" + name + "\"" + (parent == null ? "" : ",\"parent\":\"" + parent + "\"")
                + ",\"pivot\":" + vector(x, y, z) + (cube.isEmpty() ? "" : ",\"cubes\":[" + cube + "]") + "}";
    }

    private static String cube(double x, double y, double z, int width, int height, int depth, int u, int v, double inflate) {
        return "{\"origin\":" + vector(x, y, z) + ",\"size\":[" + width + "," + height + "," + depth + "],\"uv\":[" + u + "," + v
                + "]" + (inflate == 0 ? "" : ",\"inflate\":" + inflate) + "}";
    }

    private static String vector(double x, double y, double z) {
        return String.format(Locale.ROOT, "[%s,%s,%s]", x, y, z);
    }
}
