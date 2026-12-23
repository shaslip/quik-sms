/*
 * Copyright (C) 2019 Moez Bhatti <moez.bhatti@gmail.com>
 *
 * This file is part of QKSMS.
 *
 * QKSMS is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * QKSMS is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with QKSMS.  If not, see <http://www.gnu.org/licenses/>.
 */
package dev.octoshrimpy.quik.feature.blocking.messages

import androidx.recyclerview.widget.ItemTouchHelper
import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDisposable
import dev.octoshrimpy.quik.R
import dev.octoshrimpy.quik.blocking.BlockingClient
import dev.octoshrimpy.quik.common.ExternalNavigator
import dev.octoshrimpy.quik.common.Navigator
import dev.octoshrimpy.quik.common.base.QkPresenter
import dev.octoshrimpy.quik.interactor.DeleteConversations
import dev.octoshrimpy.quik.interactor.MarkArchived
import dev.octoshrimpy.quik.interactor.MarkRead
import dev.octoshrimpy.quik.interactor.MarkUnread
import dev.octoshrimpy.quik.interactor.SpeakThreads
import dev.octoshrimpy.quik.manager.PermissionManager
import dev.octoshrimpy.quik.repository.ConversationRepository
import dev.octoshrimpy.quik.repository.MessageRepository
import dev.octoshrimpy.quik.util.Preferences
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import javax.inject.Inject

class BlockedMessagesPresenter @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val messageRepo: MessageRepository,
    private val blockingClient: BlockingClient,
    private val deleteConversations: DeleteConversations,
    private val markArchived: MarkArchived,
    private val markRead: MarkRead,
    private val markUnread: MarkUnread,
    private val speakThreads: SpeakThreads,
    private val navigator: Navigator,
    private val externalNavigator: ExternalNavigator,
    private val permissionManager: PermissionManager,
    private val prefs: Preferences
) : QkPresenter<BlockedMessagesView, BlockedMessagesState>(BlockedMessagesState(
        data = conversationRepo.getBlockedConversationsAsync()
)) {

    private val manuallyMarkedUnreadIds = mutableSetOf<Long>()

    override fun bindIntents(view: BlockedMessagesView) {
        super.bindIntents(view)

        // Viewing the Blocked messages screen marks all unread blocked conversations as read
        // so the Home screen blocked-messages indicator clears immediately.
        conversationRepo.getUnreadBlockedMessageCount()
                .filter { count -> count > 0 }
                .observeOn(Schedulers.io())
                .map {
                    conversationRepo.getUnreadBlockedThreadIds()
                            .filterNot { id -> id in manuallyMarkedUnreadIds }
                }
                .filter { ids -> ids.isNotEmpty() }
                .observeOn(AndroidSchedulers.mainThread())
                .autoDisposable(view.scope())
                .subscribe { unreadThreadIds ->
                    newState { copy(highlightedUnreadIds = highlightedUnreadIds + unreadThreadIds) }
                    markRead.execute(unreadThreadIds)
                }

        view.menuReadyIntent
                .autoDisposable(view.scope())
                .subscribe { newState { copy() } }

        view.optionsItemIntent
                .filter { itemId -> itemId == R.id.select_all }
                .autoDisposable(view.scope())
                .subscribe { view.toggleSelectAll() }

        view.optionsItemIntent
                .filter { itemId -> itemId != R.id.select_all }
                .withLatestFrom(view.selectionChanges) { itemId, conversations ->
                    when (itemId) {
                        R.id.block -> {
                            val ids = conversations.toList()
                            manuallyMarkedUnreadIds.removeAll(ids.toSet())
                            newState { copy(highlightedUnreadIds = highlightedUnreadIds - ids.toSet()) }
                            view.showBlockingDialog(ids, false)
                            view.clearSelection()
                        }
                        R.id.delete -> {
                            if (!permissionManager.isDefaultSms()) {
                                view.requestDefaultSms()
                            } else {
                                view.showDeleteDialog(conversations.toList())
                            }
                        }
                    }

                }
                .autoDisposable(view.scope())
                .subscribe()

        view.confirmDeleteIntent
                .autoDisposable(view.scope())
                .subscribe { conversations ->
                    val idSet = conversations.toSet()
                    manuallyMarkedUnreadIds.removeAll(idSet)
                    newState { copy(highlightedUnreadIds = highlightedUnreadIds - idSet) }
                    deleteConversations.execute(conversations)
                    view.clearSelection()
                }

        view.swipeConversationIntent
                .autoDisposable(view.scope())
                .subscribe { (threadId, direction) ->
                    val action =
                        if (direction == ItemTouchHelper.RIGHT) prefs.swipeRight.get()
                        else prefs.swipeLeft.get()
                    when (action) {
                        Preferences.SWIPE_ACTION_ARCHIVE ->
                            markArchived.execute(listOf(threadId))
                        Preferences.SWIPE_ACTION_DELETE -> {
                            if (!permissionManager.isDefaultSms()) {
                                view.requestDefaultSms()
                            } else {
                                view.showDeleteDialog(listOf(threadId))
                            }
                        }
                        Preferences.SWIPE_ACTION_BLOCK -> {
                            manuallyMarkedUnreadIds.remove(threadId)
                            newState { copy(highlightedUnreadIds = highlightedUnreadIds - threadId) }
                            view.showBlockingDialog(listOf(threadId), false)
                        }
                        Preferences.SWIPE_ACTION_CALL -> {
                            (
                                messageRepo.getMessagesSync(threadId).lastOrNull { !it.isMe() }
                                    ?.address
                                ?: conversationRepo.getConversation(threadId)
                                    ?.recipients?.firstOrNull()?.address
                            )?.let(externalNavigator::makePhoneCall)
                        }
                        Preferences.SWIPE_ACTION_READ -> {
                            manuallyMarkedUnreadIds.remove(threadId)
                            newState { copy(highlightedUnreadIds = highlightedUnreadIds - threadId) }
                            markRead.execute(listOf(threadId))
                        }
                        Preferences.SWIPE_ACTION_UNREAD -> {
                            manuallyMarkedUnreadIds.add(threadId)
                            newState { copy(highlightedUnreadIds = highlightedUnreadIds + threadId) }
                            markUnread.execute(listOf(threadId))
                        }
                        Preferences.SWIPE_ACTION_SPEAK ->
                            speakThreads.execute(listOf(threadId))
                    }
                }

        view.conversationClicks
                .autoDisposable(view.scope())
                .subscribe { threadId ->
                    manuallyMarkedUnreadIds.remove(threadId)
                    newState { copy(highlightedUnreadIds = highlightedUnreadIds - threadId) }
                    markRead.execute(listOf(threadId))
                    navigator.showConversation(threadId)
                }

        view.selectionChanges
                .autoDisposable(view.scope())
                .subscribe { selection -> newState { copy(selected = selection.size) } }

        view.backClicked
                .withLatestFrom(state) { _, state ->
                    when (state.selected) {
                        0 -> view.goBack()
                        else -> view.clearSelection()
                    }
                }
                .autoDisposable(view.scope())
                .subscribe()
    }

}
