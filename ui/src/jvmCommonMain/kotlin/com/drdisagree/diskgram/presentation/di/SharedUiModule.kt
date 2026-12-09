package com.drdisagree.diskgram.presentation.di

import com.drdisagree.diskgram.presentation.AppViewModel
import com.drdisagree.diskgram.presentation.channels.ChannelsViewModel
import com.drdisagree.diskgram.presentation.collection.CollectionViewModel
import com.drdisagree.diskgram.presentation.files.FileClipboard
import com.drdisagree.diskgram.presentation.files.FilesViewModel
import com.drdisagree.diskgram.presentation.gallery.GalleryViewModel
import com.drdisagree.diskgram.presentation.home.HomeViewModel
import com.drdisagree.diskgram.presentation.onboarding.OnboardingViewModel
import com.drdisagree.diskgram.presentation.note.NoteEditorViewModel
import com.drdisagree.diskgram.presentation.preview.PreviewContentResolver
import com.drdisagree.diskgram.presentation.preview.PreviewViewModel
import com.drdisagree.diskgram.presentation.proxy.ProxyViewModel
import com.drdisagree.diskgram.presentation.search.SearchViewModel
import com.drdisagree.diskgram.presentation.settings.ExclusionsViewModel
import com.drdisagree.diskgram.presentation.settings.SettingsViewModel
import com.drdisagree.diskgram.presentation.transfers.TransfersViewModel
import com.drdisagree.diskgram.presentation.trash.TrashViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import com.drdisagree.diskgram.presentation.common.UserNotices

val sharedUiModule = module {
    singleOf(::PreviewContentResolver)
    singleOf(::FileClipboard)
    single { UserNotices() }
    viewModelOf(::AppViewModel)
    viewModelOf(::PreviewViewModel)
    viewModelOf(::ChannelsViewModel)
    viewModelOf(::CollectionViewModel)
    viewModelOf(::FilesViewModel)
    viewModelOf(::GalleryViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::NoteEditorViewModel)
    viewModelOf(::ProxyViewModel)
    viewModelOf(::SearchViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::ExclusionsViewModel)
    viewModelOf(::TransfersViewModel)
    viewModelOf(::TrashViewModel)
}
