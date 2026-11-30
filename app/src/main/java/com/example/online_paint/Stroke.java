package com.example.online_paint;

import java.util.ArrayList;
import java.util.List;

/** 一筆線:誰畫的 + 顏色 + 一串座標(正規化 0~1,不同螢幕大小才能對齊)。 */
public class Stroke {
    public final String id;      // 唯一編號,之後撤銷/橡皮擦靠它指定哪一筆
    public final String owner;   // 畫的人
    public final int color;
    public final List<float[]> points = new ArrayList<>();   // 每點 {x, y}

    public Stroke(String id, String owner, int color) {
        this.id = id;
        this.owner = owner;
        this.color = color;
    }
}
