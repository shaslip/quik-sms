package dev.octoshrimpy.quik.interactor

import dev.octoshrimpy.quik.model.Conversation
import dev.octoshrimpy.quik.repository.ConversationRepository
import io.reactivex.Flowable
import timber.log.Timber
import javax.inject.Inject

class DeleteExpiredTrashedConversations @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val deleteConversations: DeleteConversations
) : Interactor<Unit>() {

    override fun buildObservable(params: Unit): Flowable<*> {
        return Flowable.fromCallable {
            conversationRepo.getExpiredTrashedThreadIds(Conversation.TRASH_RETENTION_DAYS)
        }.flatMap { expiredIds ->
            if (expiredIds.isEmpty()) {
                Flowable.just(Unit)
            } else {
                Timber.d("Permanently deleting ${expiredIds.size} expired trashed conversations")
                deleteConversations.buildObservable(expiredIds)
            }
        }
    }

}
