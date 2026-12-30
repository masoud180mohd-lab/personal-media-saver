package com.mediasaver.di

import com.mediasaver.core.domain.platform.PlatformAdapter
import com.mediasaver.core.domain.platform.PlatformResolver
import com.mediasaver.core.domain.search.MediaSearcher
import com.mediasaver.platform.facebook.FacebookAdapter
import com.mediasaver.platform.instagram.InstagramAdapter
import com.mediasaver.platform.pinterest.PinterestAdapter
import com.mediasaver.platform.reddit.RedditAdapter
import com.mediasaver.platform.soundcloud.SoundCloudAdapter
import com.mediasaver.platform.tiktok.TikTokAdapter
import com.mediasaver.platform.twitter.TwitterAdapter
import com.mediasaver.platform.whatsapp.WhatsAppAdapter
import com.mediasaver.platform.youtube.YouTubeAdapter
import com.mediasaver.platform.youtube.YouTubeMediaSearcher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module responsible for registering and injecting [PlatformAdapter] implementations
 * and binding the centralized [PlatformResolver].
 */
@Module
@InstallIn(SingletonComponent::class)
object PlatformModule {

    @Provides
    @Singleton
    fun providePlatformAdapters(
        youTubeAdapter: YouTubeAdapter,
        tikTokAdapter: TikTokAdapter,
        whatsAppAdapter: WhatsAppAdapter,
        instagramAdapter: InstagramAdapter,
        facebookAdapter: FacebookAdapter,
        twitterAdapter: TwitterAdapter,
        pinterestAdapter: PinterestAdapter,
        redditAdapter: RedditAdapter,
        soundCloudAdapter: SoundCloudAdapter
    ): @JvmSuppressWildcards List<PlatformAdapter> {
        return listOf(
            youTubeAdapter,
            tikTokAdapter,
            whatsAppAdapter,
            instagramAdapter,
            facebookAdapter,
            twitterAdapter,
            pinterestAdapter,
            redditAdapter,
            soundCloudAdapter
        )
    }

    @Provides
    @Singleton
    fun provideMediaSearcher(
        youTubeMediaSearcher: YouTubeMediaSearcher
    ): MediaSearcher = youTubeMediaSearcher
}
