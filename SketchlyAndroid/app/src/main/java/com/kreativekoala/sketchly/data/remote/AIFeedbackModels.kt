package com.kreativekoala.sketchly.data.remote

/**
 * Feedback for one drawing, produced on-device by OnDeviceFeedbackEngine.
 * Same fields as the iOS app's feedback model.
 */
data class AIDrawingFeedbackDto(
    val proportions: FeedbackItemDto,
    val shading: FeedbackItemDto,
    val lineWeight: FeedbackItemDto,
    val composition: FeedbackItemDto,
    val overallScore: Int,
    val encouragement: String,
    val topTip: String
) {
        data class FeedbackItemDto(
        val score: Int,
        val comment: String,
        val suggestions: List<String> = emptyList()
    )
}
