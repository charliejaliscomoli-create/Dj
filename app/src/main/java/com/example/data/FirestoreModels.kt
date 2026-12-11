package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val defaultPlayerPackage: String = "com.google.android.apps.youtube.music",
    val djEnergyLevel: String = "Equilibrado",
    val djActiveSessionMood: String = "Sesión libre",
    val memoryEnabled: Boolean = true,
    val djExplainRecommendations: Boolean = true,
    val djAvoidRepeats: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFavoriteArtist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val genreHint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFavoriteGenre(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val eraHint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFavoriteTrack(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val artist: String = "",
    val albumOrEra: String = "",
    val searchQuery: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPreferredPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val moodOrGenre: String = "",
    val searchQuery: String = "",
    val preferredPlatform: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudRequestHistoryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userPrompt: String = "",
    val djReply: String = "",
    val resolvedQuery: String = "",
    val targetAppName: String = "",
    val actionStatusLabel: String = "",
    val genreTag: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
