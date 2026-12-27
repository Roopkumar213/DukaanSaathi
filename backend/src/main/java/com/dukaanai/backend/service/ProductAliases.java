package com.dukaanai.backend.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class ProductAliases {
    private static final Map<String, String[]> productSynonyms = new LinkedHashMap<>();
    static {
        productSynonyms.put("rice", new String[]{"rice", "chawal", "biyyam", "arisi", "akki", "tandul", "चावल", "బియ్యం", "அரிசி", "ಅಕ್ಕಿ"});
        productSynonyms.put("sugar", new String[]{"sugar", "cheeni", "panchadara", "sakkarai", "shakkare", "chini", "चीनी", "शक्कर", "పంచదార", "చక్కెర", "சர்க்கரை", "ಸಕ್ಕರೆ"});
        productSynonyms.put("oil", new String[]{"oil", "tel", "noone", "ennai", "yenne", "तेल", "నూనె", "எண்ணெய்", "ಎಣ್ಣೆ"});
        productSynonyms.put("dal", new String[]{"dal", "daal", "pappu", "paruppu", "bele", "दाल", "పప్పు", "பருப்பு", "ಬೇಳೆ"});
        productSynonyms.put("atta", new String[]{"atta", "आटा", "गेंहू", "గోధుమ", "கோதுமை", "ಗೋಧಿ"});
        productSynonyms.put("milk", new String[]{"milk", "doodh", "paalu", "paal", "haalu", "दूध", "పాలు", "పాల", "பால்", "ಹಾಲು"});
        productSynonyms.put("tea", new String[]{"tea", "chai", "chaaya", "chaa", "चाय", "టీ", "தேநீர்", "ಟೀ"});
        productSynonyms.put("surf", new String[]{"surf", "surf excel"});
        productSynonyms.put("biscuit", new String[]{"biscuit", "biscuits", "cookie", "बिस्कुट", "బిస్కెట్"});
        productSynonyms.put("turmeric", new String[]{"turmeric","haldi","हल्दी","పసుపు","pasupu"});
        productSynonyms.put("salt", new String[]{"salt", "namak", "uppu", "नमक", "ఉప్పు", "உப்பு", "ಉಪ್ಪು"});

    }

    static String canonical(String name) {
        for (var entry : productSynonyms.entrySet()) {
            for (String alias : entry.getValue()) {
                if (name.trim().equalsIgnoreCase(alias)) return entry.getKey();
            }
        }
        return name.trim();
    }

    static boolean mentioned(String question, String name) {
        if (name.isBlank()) return false;
        for (var alias : productSynonyms.getOrDefault(canonical(name), new String[]{name})) {
            if (Pattern.compile("(?U)(?<![\\p{L}\\p{M}])" + Pattern.quote(alias) + "(?![\\p{L}\\p{M}])")
                    .matcher(question).find()) return true;
        }
        return false;
    }

    static String inQuestion(String question) {
        for (var entry : productSynonyms.entrySet()) {
            for (String alias : entry.getValue()) {
                if (Pattern.compile("(?U)\\b" + Pattern.quote(alias) + "\\b").matcher(question).find()) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }
}
