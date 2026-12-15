package com.infochain.sss.data.model;

public class AchievementConfig {
    public final String id;
    public final String icon;
    public final String name;
    public final String desc;
    public final String popupMsg;
    public final int reward;
    public final int target;
    public final String unit;

    public AchievementConfig(
            String id, String icon, String name, String desc,
            String popupMsg, int reward, int target, String unit) {
        this.id = id;
        this.icon = icon;
        this.name = name;
        this.desc = desc;
        this.popupMsg = popupMsg;
        this.reward = reward;
        this.target = target;
        this.unit = unit;
    }
}
