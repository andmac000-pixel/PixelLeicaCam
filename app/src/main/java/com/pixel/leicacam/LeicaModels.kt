package com.pixel.leicacam

enum class PixelLens(
    val label: String,
    val focalMm: Int,
    val aperture: String,
    val approxFov: Float
) {
    ULTRAWIDE("0.5x", 12, "ƒ/1.7", 123f),
    WIDE("1x", 24, "ƒ/1.68", 82f),
    TELEPHOTO("5x", 110, "ƒ/2.8", 23f)
}

enum class LeicaLook(
    val title: String,
    val exposureOffset: Int,
    val shaderMode: Int
) {
    AUTHENTIC("Leica Authentic", -2, 0),
    VIBRANT("Leica Vibrant", 0, 1),
    MONOCHROM("Leica Monochrom", -1, 2),
    CLASSIC_FILM("M-Film 400", -1, 3)
}
