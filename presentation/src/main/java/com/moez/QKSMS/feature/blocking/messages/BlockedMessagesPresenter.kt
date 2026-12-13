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

import com.uber.autodispose.android.lifecycle.scope
import com.uber.autodispose.autoDisposable
import dev.octoshrimpy.quik.R
import dev.octoshrimpy.quik.blocking.BlockingClient
import dev.octoshrimpy.quik.common.Navigator
import dev.octoshrimpy.quik.common.base.QkPresenter
import dev.octoshrimpy.quik.interactor.DeleteConversations
import dev.octoshrimpy.quik.interactor.MarkRead
import dev.octoshrimpy.quik.interactor.MarkTrashed
import dev.octoshrimpy.quik.interactor.MarkUntrashed
import dev.octoshrimpy.quik.repository.ConversationRepository
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import javax.inject.Inject

class BlockedMessagesPresenter @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val blockingClient: BlockingClient,
    private val deleteConversations: DeleteConversations,
    private val markRead: MarkRead,
    private val markTrashed: MarkTrashed,
    private val markUntrashed: MarkUntrashed,
    private val navigator: Navigator
) : QkPresenter<BlockedMessagesView, BlockedMessagesState>(BlockedMessagesState(
        data = conversationRepo.getBlockedConversationsAsync()
)) {

    private var lastTrashedThreadIds = listOf<Long>()

    override fun bindIntents(view: BlockedMessagesView) {
        super.bindIntents(view)

        // Viewing the Blocked messages screen marks all unread blocked conversations as read
        // so the Home screen blocked-messages indicator clears immediately.
        conversationRepo.getUnreadBlockedMessageCount()
                .filter { count -> count > 0 }
                .observeOn(Schedulers.io())
                .map { conversationRepo.getUnreadBlockedThreadIds() }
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
                .withLatestFrom(view.selectionChanges) { itemId, conversations ->
                    when (itemId) {
                        R.id.block -> {
                            view.showBlockingDialog(conversations, false)
                            view.clearSelection()
                        }
                        R.id.delete -> {
                            lastTrashedThreadIds = conversations.toList()
                            markTrashed.execute(lastTrashedThreadIds)
                            view.showTrashedSnackbar(lastTrashedThreadIds.size)
                            view.clearSelection()
                        }
                    }

                }
                .autoDisposable(view.scope())
                .subscribe()

        view.confirmDeleteIntent
                .autoDisposable(view.scope())
                .subscribe { conversations ->
                    deleteConversations.execute(conversations)
                    view.clearSelection()
                }

        view.undoTrashIntent
                .autoDisposable(view.scope())
                .subscribe {
                    if (lastTrashedThreadIds.isNotEmpty()) {
                        markUntrashed.execute(lastTrashedThreadIds)
                        lastTrashedThreadIds = listOf()
                    }
                }

        view.conversationClicks
                .autoDisposable(view.scope())
                .subscribe { threadId -> navigator.showConversation(threadId) }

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
