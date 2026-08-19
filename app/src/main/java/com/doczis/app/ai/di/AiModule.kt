package com.doczis.app.ai.di

import android.content.Context
import com.doczis.app.ai.inference.GeminiEngine
import com.doczis.app.ai.inference.LLMEngine
import com.doczis.app.ai.memory.ChatHistoryManager
import com.doczis.app.ai.memory.ChatHistoryManagerImpl
import com.doczis.app.ai.memory.ConversationMemory
import com.doczis.app.ai.memory.ConversationMemoryImpl
import com.doczis.app.ai.prompt.PromptBuilder
import com.doczis.app.ai.prompt.PromptBuilderImpl
import com.doczis.app.ai.repository.AiRepository
import com.doczis.app.ai.repository.AiRepositoryImpl
import com.doczis.app.util.SettingsManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {

    @Binds
    @Singleton
    abstract fun bindLLMEngine(impl: GeminiEngine): LLMEngine

    @Binds
    @Singleton
    abstract fun bindPromptBuilder(impl: PromptBuilderImpl): PromptBuilder

    @Binds
    @Singleton
    abstract fun bindConversationMemory(impl: ConversationMemoryImpl): ConversationMemory

    @Binds
    @Singleton
    abstract fun bindChatHistoryManager(impl: ChatHistoryManagerImpl): ChatHistoryManager

    @Binds
    @Singleton
    abstract fun bindAiRepository(impl: AiRepositoryImpl): AiRepository

    companion object {
        @Provides
        @Singleton
        fun provideSettingsManager(@ApplicationContext context: Context): SettingsManager {
            return SettingsManager(context)
        }
    }
}
