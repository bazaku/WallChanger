package com.example.wallchanger.wallpaper

fun <T> pickRandom(items: List<T>): T? =
    if (items.isEmpty()) null else items.random()
