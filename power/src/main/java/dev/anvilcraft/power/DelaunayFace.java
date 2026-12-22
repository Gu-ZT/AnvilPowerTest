package dev.anvilcraft.power;

/// 四面体的一个面。顶点索引按插入顺序递增，使相邻四面体共享的面可以直接判等。
record DelaunayFace(int a, int b, int c) {}
