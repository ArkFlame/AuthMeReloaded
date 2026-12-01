package fr.xephi.authme.util.lazytags;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces tags lazily by first determining which tags are being used
 * and only applying those replacements afterwards.
 *
 * @param <A> the argument type
 */
public final class TagReplacer<A> {

    private final List<Tag<A>> tags;
    private final Collection<String> messages;
    private final List<String> tagNames;
    private final Pattern tagPattern;

    /**
     * Private constructor. Use {@link #newReplacer(Collection, Collection)}.
     *
     * @param tags the tags that are being used in the messages
     * @param messages the messages
     */
    private TagReplacer(List<Tag<A>> tags, Collection<String> messages) {
        this.tags = tags;
        this.messages = messages;
        this.tagNames = new ArrayList<>(tags.size());
        StringBuilder regex = new StringBuilder();
        for (Tag<A> tag : tags) {
            String name = tag.getName();
            this.tagNames.add(name);
            if (regex.length() > 0) {
                regex.append('|');
            }
            regex.append(Pattern.quote(name));
        }
        // One compiled matcher replaces every tag in a single pass. String#replace would
        // compile a literal pattern per tag per message and re-scan values inserted earlier.
        this.tagPattern = regex.length() == 0 ? null : Pattern.compile(regex.toString());
    }

    /**
     * Creates a new instance of this class, which will provide the given
     * messages adapted with the provided tags.
     *
     * @param allTags all available tags
     * @param messages the messages to use
     * @param <A> the argument type
     * @return new tag replacer instance
     */
    public static <A> TagReplacer<A> newReplacer(Collection<Tag<A>> allTags, Collection<String> messages) {
        List<Tag<A>> usedTags = determineUsedTags(allTags, messages);
        return new TagReplacer<>(usedTags, messages);
    }

    /**
     * Returns the messages with the tags applied for the given argument.
     *
     * @param argument the argument to get the messages for
     * @return the adapted messages
     */
    public List<String> getAdaptedMessages(A argument) {
        Map<String, String> values = new HashMap<>(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            values.putIfAbsent(tagNames.get(i), tags.get(i).getValue(argument));
        }
        List<String> adaptedMessages = new ArrayList<>(messages.size());
        if (tagPattern == null) {
            adaptedMessages.addAll(messages);
            return adaptedMessages;
        }
        for (String line : messages) {
            Matcher matcher = tagPattern.matcher(line);
            StringBuffer adaptedLine = new StringBuffer(line.length());
            while (matcher.find()) {
                matcher.appendReplacement(adaptedLine, Matcher.quoteReplacement(values.get(matcher.group())));
            }
            matcher.appendTail(adaptedLine);
            adaptedMessages.add(adaptedLine.toString());
        }
        return adaptedMessages;
    }

    /**
     * Determines which tags are used somewhere in the given list of messages.
     *
     * @param allTags all available tags
     * @param messages the messages
     * @param <A> argument type
     * @return tags used at least once
     */
    private static <A> List<Tag<A>> determineUsedTags(Collection<Tag<A>> allTags, Collection<String> messages) {
        List<Tag<A>> usedTags = new ArrayList<>(allTags.size());
        for (Tag<A> tag : allTags) {
            String name = tag.getName();
            for (String message : messages) {
                if (message.contains(name)) {
                    usedTags.add(tag);
                    break;
                }
            }
        }
        return usedTags;
    }
}
