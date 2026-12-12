package com.example.economysmp;

import java.util.HashMap;
import java.util.Map;

public class PlayerData {
    public double money;
    public long shards;
    public long playtime; // seconds
    public String rank = "default";
    public long kitClaimed = 0; // epoch millis of last /kit (old)
    public int extraHomes = 0;  // home slots bought with shards
    public final Map<String, Long> kitTimes = new HashMap<>(); // kit id -> last claim (epoch millis)

    public PlayerData(double money, long shards, long playtime) {
        this.money = money;
        this.shards = shards;
        this.playtime = playtime;
    }
}
