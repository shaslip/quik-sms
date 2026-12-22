/*
 * Copyright (C) 2017 Moez Bhatti <moez.bhatti@gmail.com>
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
package dev.octoshrimpy.quik.feature.compose

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ClickableSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.util.Linkify
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jakewharton.rxbinding2.view.clicks
import com.moez.QKSMS.common.QkMediaPlayer
import dev.octoshrimpy.quik.R
import dev.octoshrimpy.quik.common.base.QkRealmAdapter
import dev.octoshrimpy.quik.common.base.QkViewHolder
import dev.octoshrimpy.quik.common.util.Colors
import dev.octoshrimpy.quik.common.util.DateFormatter
import dev.octoshrimpy.quik.common.util.TextViewStyler
import dev.octoshrimpy.quik.common.util.extensions.dpToPx
import dev.octoshrimpy.quik.common.util.extensions.setBackgroundTint
import dev.octoshrimpy.quik.common.util.extensions.setPadding
import dev.octoshrimpy.quik.common.util.extensions.setTint
import dev.octoshrimpy.quik.common.util.extensions.setVisible
import dev.octoshrimpy.quik.common.util.extensions.withAlpha
import dev.octoshrimpy.quik.compat.SubscriptionManagerCompat
import dev.octoshrimpy.quik.extensions.isSmil
import dev.octoshrimpy.quik.extensions.isText
import dev.octoshrimpy.quik.extensions.joinTo
import dev.octoshrimpy.quik.extensions.millisecondsToMinutes
import dev.octoshrimpy.quik.extensions.truncateWithEllipses
import dev.octoshrimpy.quik.feature.compose.BubbleUtils.canGroup
import dev.octoshrimpy.quik.feature.compose.BubbleUtils.getBubble
import dev.octoshrimpy.quik.feature.compose.part.PartsAdapter
import dev.octoshrimpy.quik.feature.extensions.isEmojiOnly
import dev.octoshrimpy.quik.feature.scheduled.ScheduledMessageAttachmentAdapter
import dev.octoshrimpy.quik.model.Conversation
import dev.octoshrimpy.quik.model.Message
import dev.octoshrimpy.quik.model.Recipient
import dev.octoshrimpy.quik.model.ScheduledMessage
import dev.octoshrimpy.quik.databinding.MessageListItemInBinding
import dev.octoshrimpy.quik.databinding.MessageListItemOutBinding
import dev.octoshrimpy.quik.databinding.ScheduledMessageListItemOutBinding
import dev.octoshrimpy.quik.util.PhoneNumberUtils
import dev.octoshrimpy.quik.util.Preferences
import io.reactivex.disposables.Disposable
import io.reactivex.subjects.PublishSubject
import io.reactivex.subjects.Subject
import io.realm.OrderedRealmCollection
import io.realm.RealmChangeListener
import io.realm.RealmResults
import java.util.*
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider

class MessagesAdapter @Inject constructor(
    subscriptionManager: SubscriptionManagerCompat,
    private val context: Context,
    private val colors: Colors,
    private val dateFormatter: DateFormatter,
    private val partsAdapterProvider: Provider<PartsAdapter>,
    private val phoneNumberUtils: PhoneNumberUtils,
    private val prefs: Preferences,
    private val textViewStyler: TextViewStyler,
) : QkRealmAdapter<Message, QkViewHolder>() {
    class AudioState(
        var partId: Long = -1,
        var state: QkMediaPlayer.PlayingState = QkMediaPlayer.PlayingState.Stopped,
        var seekBarUpdater: Disposable? = null,
        var viewHolder: QkViewHolder? = null
    )

    companion object {
        private const val VIEW_TYPE_MESSAGE_IN = 0
        private const val VIEW_TYPE_MESSAGE_OUT = 1
        private const val VIEW_TYPE_SCHEDULED_OUT = 2

        private const val MAX_MESSAGE_DISPLAY_LENGTH = 5000

        internal enum class BubbleTapAction {
            TOGGLE_SELECTION,
            OPEN_LINK,
            TOGGLE_STATUS
        }

        internal fun resolveBubbleTapAction(
            hasSelection: Boolean,
            hasClickedSpan: Boolean
        ): BubbleTapAction = when {
            hasSelection -> BubbleTapAction.TOGGLE_SELECTION
            hasClickedSpan -> BubbleTapAction.OPEN_LINK
            else -> BubbleTapAction.TOGGLE_STATUS
        }

        internal fun findClickableSpanInText(
            text: CharSequence?,
            offset: Int
        ): ClickableSpan? {
            val spanned = text as? Spanned ?: return null
            if (offset < 0 || offset > spanned.length) return null
            return spanned.getSpans(offset, offset, ClickableSpan::class.java).firstOrNull()
        }
    }

    // click events passed back to compose view model
    val partClicks: Subject<Long> = PublishSubject.create()
    val messageLinkClicks: Subject<Uri> = PublishSubject.create()
    val cancelSendingClicks: Subject<Long> = PublishSubject.create()
    val sendNowClicks: Subject<Long> = PublishSubject.create()
    val resendClicks: Subject<Long> = PublishSubject.create()
    val partContextMenuRegistrar: Subject<View> = PublishSubject.create()
    val reactionClicks: Subject<Long> = PublishSubject.create()
    val scheduledMessageClicks: Subject<Long> = PublishSubject.create()

    private var messagesResults: RealmResults<Message>? = null
    private var attachedRecyclerView: RecyclerView? = null
    private var lastRegularCount: Int = 0
    private var lastScheduledCount: Int = 0

    val regularItemCount: Int
        get() = messagesResults?.takeIf { it.isValid && it.isLoaded }?.size ?: 0

    private val scheduledItemCount: Int
        get() = scheduledMessages?.takeIf { it.isValid && it.isLoaded }?.size ?: 0

    override val selectableItemCount: Int
        get() = regularItemCount

    private val messagesChangeListener = RealmChangeListener<RealmResults<Message>> {
        val prevTotal = lastRegularCount + lastScheduledCount
        val newRegular = regularItemCount
        val addedRegular = newRegular > lastRegularCount
        lastRegularCount = newRegular

        refreshEmptyView()
        notifyDataSetChanged()

        if (addedRegular) {
            scrollToBottomIfNearEnd(prevTotal, force = false)
        }
    }

    private val scheduledChangeListener = RealmChangeListener<RealmResults<ScheduledMessage>> {
        val prevTotal = lastRegularCount + lastScheduledCount
        val newScheduled = scheduledItemCount
        val addedScheduled = newScheduled > lastScheduledCount
        lastScheduledCount = newScheduled

        refreshEmptyView()
        notifyDataSetChanged()

        if (addedScheduled) {
            scrollToBottomIfNearEnd(prevTotal, force = true)
        }
    }

    var data: Pair<Conversation, RealmResults<Message>>? = null
        set(value) {
            if (field === value) return

            messagesResults?.takeIf { it.isValid && !it.isFrozen }?.removeChangeListener(messagesChangeListener)
            field = value
            messagesResults = value?.second
            contactCache.clear()

            if (attachedRecyclerView != null) {
                messagesResults?.takeIf { it.isValid && !it.isFrozen }?.addChangeListener(messagesChangeListener)
            }
            lastRegularCount = regularItemCount
            refreshEmptyView()
            notifyDataSetChanged()
        }

    var scheduledMessages: RealmResults<ScheduledMessage>? = null
        set(value) {
            if (field === value) return

            field?.takeIf { it.isValid && !it.isFrozen }?.removeChangeListener(scheduledChangeListener)
            field = value
            if (attachedRecyclerView != null) {
                value?.takeIf { it.isValid && !it.isFrozen }?.addChangeListener(scheduledChangeListener)
            }
            lastScheduledCount = scheduledItemCount
            refreshEmptyView()
            notifyDataSetChanged()
        }

    override fun getData(): OrderedRealmCollection<Message>? = messagesResults

    override fun isAdapterEmpty(): Boolean {
        return messagesResults?.isLoaded == true && regularItemCount == 0 && scheduledItemCount == 0
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
        messagesResults?.takeIf { it.isValid && !it.isFrozen }?.addChangeListener(messagesChangeListener)
        scheduledMessages?.takeIf { it.isValid && !it.isFrozen }?.addChangeListener(scheduledChangeListener)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        attachedRecyclerView = null
        messagesResults?.takeIf { it.isValid && !it.isFrozen }?.removeChangeListener(messagesChangeListener)
        scheduledMessages?.takeIf { it.isValid && !it.isFrozen }?.removeChangeListener(scheduledChangeListener)
    }

    private fun scrollToBottomIfNearEnd(prevTotal: Int, force: Boolean) {
        val rv = attachedRecyclerView ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        val total = itemCount
        if (total <= 0) return

        val lastVisible = lm.findLastVisibleItemPosition()
        if (force || prevTotal == 0 || lastVisible >= prevTotal - 2) {
            rv.scrollToPosition(total - 1)
        }
    }

    override fun getItemCount(): Int = regularItemCount + scheduledItemCount

    override fun getItem(index: Int): Message? {
        val list = messagesResults?.takeIf { it.isValid && it.isLoaded } ?: return null
        return if (index in 0 until list.size) list[index] else null
    }

    private fun getScheduledItem(position: Int): ScheduledMessage? {
        val list = scheduledMessages?.takeIf { it.isValid && it.isLoaded } ?: return null
        val scheduledIndex = position - regularItemCount
        return if (scheduledIndex in 0 until list.size) list[scheduledIndex] else null
    }

    /**
     * Safely return the conversation, if available
     */
    private val conversation: Conversation?
        get() = data?.first?.takeIf { it.isValid }

    private val contactCache = ContactCache()
    private val expanded = HashMap<Long, Boolean>()
    private val subs = subscriptionManager.activeSubscriptionInfoList

    var theme: Colors.Theme = colors.theme()

    private val audioState = AudioState()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QkViewHolder {
        // Use the parent's context to inflate the layout, otherwise link clicks will crash the app
        val inflater = LayoutInflater.from(parent.context)

        if (viewType == VIEW_TYPE_SCHEDULED_OUT) {
            val binding = ScheduledMessageListItemOutBinding.inflate(inflater, parent, false)
            val attachmentAdapter = ScheduledMessageAttachmentAdapter(context)
            binding.attachments.adapter = attachmentAdapter
            return QkViewHolder(binding.root).apply {
                val emitScheduledClick = {
                    getScheduledItem(adapterPosition)?.let { scheduled ->
                        scheduledMessageClicks.onNext(scheduled.id)
                    }
                }
                binding.root.setOnClickListener { emitScheduledClick() }
                binding.root.setOnLongClickListener { emitScheduledClick(); true }
                binding.body.setOnClickListener { emitScheduledClick() }
                binding.body.setOnLongClickListener { emitScheduledClick(); true }
                binding.scheduleIcon.setOnClickListener { emitScheduledClick() }
                binding.scheduleIcon.setOnLongClickListener { emitScheduledClick(); true }
                attachmentAdapter.onItemClick = { emitScheduledClick() }
            }
        }

        val view: View
        val body: TextView
        val parts: View
        val status: View

        if (viewType == VIEW_TYPE_MESSAGE_OUT) {
            val binding = MessageListItemOutBinding.inflate(inflater, parent, false)
            view = binding.root
            body = binding.body
            parts = binding.parts
            status = binding.status
            binding.cancelIcon.setTint(theme.theme)
            binding.cancel.setTint(theme.theme)
            binding.sendNowIcon.setTint(theme.theme)
            binding.resendIcon.setTint(theme.theme)
        } else {
            val binding = MessageListItemInBinding.inflate(inflater, parent, false)
            view = binding.root
            body = binding.body
            parts = binding.parts
            status = binding.status
        }

        body.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE

        // register recycler view with compose activity for context menus
        partContextMenuRegistrar.onNext(parts)

        var lastBodyTouchX = 0f
        var lastBodyTouchY = 0f

        return QkViewHolder(view).apply {
            val handleMessageTap = {
                getItem(adapterPosition)?.let {
                    when (toggleSelection(it.id, false)) {
                        true -> view.isActivated = isSelected(it.id)
                        false -> {
                            expanded[it.id] = status.visibility != View.VISIBLE
                            notifyItemChanged(adapterPosition)
                        }
                    }
                }
            }
            val handleMessageLongPress = {
                getItem(adapterPosition)?.let {
                    toggleSelection(it.id)
                    view.isActivated = isSelected(it.id)
                }
            }

            view.setOnClickListener { handleMessageTap() }
            view.setOnLongClickListener {
                handleMessageLongPress()
                true
            }

            body.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_UP) {
                    lastBodyTouchX = event.x
                    lastBodyTouchY = event.y
                }
                false
            }
            body.setOnClickListener {
                val item = getItem(adapterPosition) ?: return@setOnClickListener
                val clickedSpan = if (hasSelection()) null else findClickableSpanAt(body, lastBodyTouchX, lastBodyTouchY)
                when (resolveBubbleTapAction(hasSelection(), clickedSpan != null)) {
                    BubbleTapAction.TOGGLE_SELECTION -> {
                        toggleSelection(item.id, false)
                        view.isActivated = isSelected(item.id)
                    }
                    BubbleTapAction.OPEN_LINK -> clickedSpan?.onClick(body)
                    BubbleTapAction.TOGGLE_STATUS -> {
                        expanded[item.id] = status.visibility != View.VISIBLE
                        notifyItemChanged(adapterPosition)
                    }
                }
            }
            body.setOnLongClickListener {
                handleMessageLongPress()
                true
            }
        }
    }

    override fun onBindViewHolder(holder: QkViewHolder, position: Int) {
        if (getItemViewType(position) == VIEW_TYPE_SCHEDULED_OUT) {
            val scheduled = getScheduledItem(position) ?: return
            bindScheduledMessage(holder, scheduled)
            return
        }

        val message = getItem(position) ?: return
        val previous = if (position == 0) null else getItem(position - 1)
        val next = if (position == itemCount - 1) null else getItem(position + 1)

        val theme = when (message.isOutgoingMessage()) {
            true -> colors.theme()
            false -> colors.theme(contactCache[message.address])
        }

        // Update the selected state
        holder.itemView.isActivated = isSelected(message.id) || highlight == message.id

        // Get views based on message type
        val isOutgoing = message.isMe()
        val timestamp: TextView
        val simIndex: TextView
        val sim: ImageView
        val body: TextView
        val parts: androidx.recyclerview.widget.RecyclerView
        val reactions: View
        val reactionText: TextView
        val status: TextView

        if (isOutgoing) {
            val binding = MessageListItemOutBinding.bind(holder.itemView)
            timestamp = binding.timestamp
            simIndex = binding.simIndex
            sim = binding.sim
            body = binding.body
            parts = binding.parts
            reactions = binding.reactions
            reactionText = binding.reactionText
            status = binding.status

            // bind the cancelFrame (cancel button) and send now button
            val isCancellable = message.isSending() && message.date > System.currentTimeMillis()

            if (isCancellable) {
                binding.cancelFrame.visibility = View.VISIBLE
                binding.sendNowIcon.visibility = View.VISIBLE

                binding.cancelFrame.setOnClickListener { cancelSendingClicks.onNext(message.id) }
                binding.sendNowIcon.setOnClickListener { sendNowClicks.onNext(message.id) }

                binding.cancel.progress = 2

                val delay = when (prefs.sendDelay.get()) {
                    Preferences.SEND_DELAY_SHORT -> 3000
                    Preferences.SEND_DELAY_MEDIUM -> 5000
                    Preferences.SEND_DELAY_LONG -> 10000
                    else -> 0
                }
                val progress =
                    (1 - (message.date - System.currentTimeMillis()) / delay.toFloat()) * 100

                ObjectAnimator.ofInt(binding.cancel, "progress", progress.toInt(), 100)
                    .setDuration(message.date - System.currentTimeMillis())
                    .start()
            } else {
                binding.cancelFrame.visibility = View.GONE
                binding.sendNowIcon.visibility = View.GONE

                binding.cancelFrame.setOnClickListener(null)
                binding.sendNowIcon.setOnClickListener(null)
            }

            // bind the resend icon view
            if (message.isFailedMessage()) {
                binding.resendIcon.visibility = View.VISIBLE
                binding.resendIcon.clicks().subscribe {
                    resendClicks.onNext(message.id)
                    binding.resendIcon.visibility = View.GONE
                }
            } else {
                binding.resendIcon.visibility = View.GONE
            }

            body.apply {
                highlightColor = theme.theme.withAlpha(0x5d)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    textSelectHandle?.setTint(theme.theme.withAlpha(0xad))
                    textSelectHandleLeft?.setTint(theme.theme.withAlpha(0xad))
                    textSelectHandleRight?.setTint(theme.theme.withAlpha(0xad))
                }
            }
        } else {
            val binding = MessageListItemInBinding.bind(holder.itemView)
            timestamp = binding.timestamp
            simIndex = binding.simIndex
            sim = binding.sim
            body = binding.body
            parts = binding.parts
            reactions = binding.reactions
            reactionText = binding.reactionText
            status = binding.status

            // Bind the avatar and bubble colour
            binding.avatar.apply {
                setRecipient(contactCache[message.address])
                setVisible(!canGroup(message, next), View.INVISIBLE)
            }

            body.apply {
                setTextColor(theme.textPrimary)
                setBackgroundTint(theme.theme)
                highlightColor = R.attr.bubbleColor.withAlpha(0x5d)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    textSelectHandle?.setTint(R.attr.bubbleColor.withAlpha(0x7d))
                    textSelectHandleLeft?.setTint(R.attr.bubbleColor.withAlpha(0x7d))
                    textSelectHandleRight?.setTint(R.attr.bubbleColor.withAlpha(0x7d))
                }
            }
        }

        val subject = message.getCleansedSubject()

        var isMsgTextTruncated = false

        // get message text to display, which may need to be truncated
        val displayText = subject.joinTo(message.getText(false), "\n").let {
            isMsgTextTruncated = (it.length > MAX_MESSAGE_DISPLAY_LENGTH)

            // make subject sub-string bold, if subject is not blank
            if (subject.isNotBlank())
                SpannableString(it.truncateWithEllipses(MAX_MESSAGE_DISPLAY_LENGTH)).apply {
                    setSpan(
                        StyleSpan(Typeface.BOLD),
                        0,
                        subject.length,
                        Spannable.SPAN_INCLUSIVE_EXCLUSIVE
                    )
                }
            else
                it.truncateWithEllipses(MAX_MESSAGE_DISPLAY_LENGTH)
        }

        // Bind the message status
        bindStatus(status, isMsgTextTruncated, message, next)

        // Bind the timestamp
        val subscription = subs.find { it.subscriptionId == message.subId }

        timestamp.apply {
            text = dateFormatter.getMessageTimestamp(message.date)
            setVisible(
                    ((message.date - (previous?.date ?: 0))
                        .millisecondsToMinutes() >= BubbleUtils.TIMESTAMP_THRESHOLD) ||
                            (message.subId != previous?.subId) &&
                            (subscription != null)
            )
        }

        simIndex.text = subscription?.simSlotIndex?.plus(1)?.toString()

        ((message.subId != previous?.subId) && (subscription != null) && (subs.size > 1)).also {
            sim.setVisible(it)
            simIndex.setVisible(it)
        }

        // Bind the grouping
        holder.itemView.setPadding(
            bottom = if (canGroup(message, next)) 0 else 16.dpToPx(context)
        )

        // Bind the body text
        val emojiOnly = displayText.isEmojiOnly()
        textViewStyler.setTextSize(
            body,
            when (emojiOnly) {
                true -> TextViewStyler.SIZE_EMOJI
                false -> TextViewStyler.SIZE_PRIMARY
            }
        )

        val spanString = SpannableStringBuilder(displayText)
        val linkMask = Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES or Linkify.PHONE_NUMBERS
        body.autoLinkMask = 0
        body.linksClickable = false
        body.movementMethod = null

        when (prefs.messageLinkHandling.get()) {
            Preferences.MESSAGE_LINK_HANDLING_BLOCK -> Unit
            Preferences.MESSAGE_LINK_HANDLING_ASK -> {
                //  manually handle link clicks if user has set to ask before opening links
                Linkify.addLinks(spanString, linkMask)

                spanString.apply {
                    for (span in getSpans(0, length, URLSpan::class.java)) {
                        val url = span.url
                        // set handler for when user touches a link into new span
                        setSpan(
                            object : ClickableSpan() {
                                override fun onClick(widget: View) {
                                    messageLinkClicks.onNext(url.toUri())
                                }
                            },
                            getSpanStart(span),
                            getSpanEnd(span),
                            getSpanFlags(span)
                        )

                        // remove original span
                        removeSpan(span)
                    }
                }
            }
            else -> Linkify.addLinks(spanString, linkMask)
        }

        body.apply {
            setText(spanString, TextView.BufferType.SPANNABLE)
            setVisible(message.isSms() || spanString.isNotBlank())

            setBackgroundResource(
                getBubble(
                    emojiOnly = emojiOnly,
                    canGroupWithPrevious = canGroup(message, previous) ||
                            message.parts.any { !it.isSmil() && !it.isText() },
                    canGroupWithNext = canGroup(message, next),
                    isMe = message.isMe()
                )
            )
        }

        // Bind the parts
        parts.adapter = partsAdapterProvider.get().apply {
            this.theme = theme
            onMessageSelectionTap = {
                val handled = toggleSelection(message.id, false)
                if (handled) {
                    holder.itemView.isActivated = isSelected(message.id)
                }
                handled
            }
            onMessageSelectionLongPress = {
                toggleSelection(message.id)
                holder.itemView.isActivated = isSelected(message.id)
            }
            setData(message, previous, next, holder, audioState)
            contextMenuValue = message.id
            clicks.subscribe(partClicks)    // part clicks gets passed back to compose view model
        }

        showEmojiReactions(reactions, reactionText, message)
    }

    private fun showEmojiReactions(reactionsContainer: View, reactionTextView: TextView, message: Message) {
        val reactions = message.emojiReactions
        val hasReactions = reactions.isNotEmpty()

        if (hasReactions) {
            val uniqueEmojis = reactions.map { it.emoji }.distinct()
            val totalCount = reactions.size

            // Show unique emojis followed by total count
            val reactionText = if (totalCount == 1) {
                uniqueEmojis.first()
            } else {
                "${uniqueEmojis.joinToString("")}\u00A0$totalCount"
            }

            reactionTextView.text = reactionText
            reactionTextView.setOnClickListener { reactionClicks.onNext(message.id) }
            reactionsContainer.setVisible(true)
        } else {
            reactionsContainer.setVisible(false)
            reactionTextView.setOnClickListener(null)
        }
    }


    private fun bindStatus(
        statusView: TextView,
        bodyTextTruncated: Boolean,
        message: Message,
        next: Message?
    ) {
        statusView.apply {
            val simLabel = subs.find { it.subscriptionId == message.subId }
                ?.simSlotIndex
                ?.plus(1)
                ?.takeIf { subs.size > 1 }
                ?.let { context.getString(R.string.message_status_sim, it) }
            val statusText = when {
                message.isSending() -> context.getString(R.string.message_status_sending)
                message.isDelivered() -> context.getString(
                    R.string.message_status_delivered,
                    dateFormatter.getTimestamp(message.dateSent)
                )
                message.isFailedMessage() -> context.getString(R.string.message_status_failed)
                bodyTextTruncated -> context.getString(R.string.message_body_too_long_to_display)
                (!message.isMe() && (conversation?.recipients?.size ?: 0) > 1) ->
                    // incoming group message
                    "${contactCache[message.address]?.getDisplayName()} • ${
                        dateFormatter.getTimestamp(message.date)}"
                else -> dateFormatter.getTimestamp(message.date)
            }
            text = simLabel?.let { "$statusText • $it" } ?: statusText

            val age = TimeUnit.MILLISECONDS.toMinutes(
                System.currentTimeMillis() - message.date
            )

            setVisible(
                when {
                    expanded[message.id] == true -> true
                    message.isSending() -> true
                    message.isFailedMessage() -> true
                    bodyTextTruncated -> true
                    expanded[message.id] == false -> false
                    ((conversation?.recipients?.size ?: 0) > 1) &&
                            !message.isMe() && next?.compareSender(message) != true -> true
                    (message.isDelivered() &&
                            (next?.isDelivered() != true) &&
                            (age <= BubbleUtils.TIMESTAMP_THRESHOLD)) -> true

                    else -> false
                }
            )
        }
    }

    private fun bindScheduledMessage(holder: QkViewHolder, scheduled: ScheduledMessage) {
        val binding = ScheduledMessageListItemOutBinding.bind(holder.itemView)
        binding.scheduleIcon.setTint(theme.theme)

        val displayBody = scheduled.body.truncateWithEllipses(MAX_MESSAGE_DISPLAY_LENGTH)
        val emojiOnly = displayBody.isNotBlank() && displayBody.isEmojiOnly()
        textViewStyler.setTextSize(
            binding.body,
            if (emojiOnly) TextViewStyler.SIZE_EMOJI else TextViewStyler.SIZE_PRIMARY
        )
        binding.body.text = displayBody
        binding.body.isVisible = displayBody.isNotBlank()
        binding.body.setBackgroundTint(theme.theme.withAlpha(0x99))

        val attachmentAdapter = binding.attachments.adapter as? ScheduledMessageAttachmentAdapter
        attachmentAdapter?.data = scheduled.attachments.map(Uri::parse)
        binding.attachments.isVisible = scheduled.attachments.isNotEmpty()

        val simLabel = subs.find { it.subscriptionId == scheduled.subId }
            ?.simSlotIndex
            ?.plus(1)
            ?.takeIf { subs.size > 1 }
            ?.let { context.getString(R.string.message_status_sim, it) }
        val scheduledStatus = context.getString(
            R.string.message_status_scheduled,
            dateFormatter.getScheduledTimestamp(scheduled.date)
        )
        binding.status.text = simLabel?.let { "$scheduledStatus • $it" } ?: scheduledStatus
    }

    override fun getItemId(position: Int): Long {
        if (position >= regularItemCount) {
            val scheduledId = getScheduledItem(position)?.id ?: return -1
            return -(scheduledId + 10_000L)
        }
        return getItem(position)?.id ?: -1
    }

    override fun getItemViewType(position: Int): Int {
        if (position >= regularItemCount) return VIEW_TYPE_SCHEDULED_OUT
        val message = getItem(position) ?: return -1
        return when (message.isMe()) {
            true -> VIEW_TYPE_MESSAGE_OUT
            false -> VIEW_TYPE_MESSAGE_IN
        }
    }

    fun expandMessages(messageIds: List<Long>, expand: Boolean) {
        messageIds.forEach { expanded[it] = expand }
        notifyDataSetChanged()
    }

    private fun findClickableSpanAt(textView: TextView, touchX: Float, touchY: Float): ClickableSpan? {
        val layout = textView.layout ?: return null
        val x = touchX - textView.totalPaddingLeft + textView.scrollX
        val y = (touchY - textView.totalPaddingTop + textView.scrollY).toInt()
        if (y < 0 || y >= layout.height) return null
        val line = layout.getLineForVertical(y)
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null
        val offset = layout.getOffsetForHorizontal(line, x)
        return findClickableSpanInText(textView.text, offset)
    }

    /**
     * Cache the contacts in a map by the address, because the messages we're binding don't have
     * a reference to the contact.
     */
    private inner class ContactCache : HashMap<String, Recipient?>() {
        override fun get(key: String): Recipient? {
            if (super.get(key)?.isValid != true)
                set(
                    key,
                    conversation?.recipients?.firstOrNull {
                        phoneNumberUtils.compare(it.address, key)
                    }
                )

            return super.get(key)?.takeIf { it.isValid }
        }

    }
}
