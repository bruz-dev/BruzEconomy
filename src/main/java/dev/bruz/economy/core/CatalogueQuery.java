package dev.bruz.economy.core;

import java.util.*;
import java.util.function.Function;

/** Shared, client-side listing search and deterministic grouping. */
public final class CatalogueQuery {
    private CatalogueQuery(){}
    private static String lower(String text){return text.toLowerCase(Locale.ROOT);}
    private static String categoryText(String category){
        return lower(category.isBlank()?"Uncategorised":category);
    }
    private static String words(String text){return text.replace('_',' ').replace('-',' ');}
    public static boolean matches(String query,String name,String id,String category){
        String term=lower(query.strip());
        if(term.isEmpty())return true;
        String group=categoryText(category);
        // Optional category-only lookup, including custom names with underscores/hyphens.
        if(term.startsWith("category:")){
            String wanted=words(term.substring("category:".length()).strip());
            return words(group).contains(wanted);
        }
        String fields=lower(name+" "+id)+" "+group+" "+words(group);
        // Every word must appear somewhere: "metals iron" narrows the category to iron goods.
        return Arrays.stream(term.split("\\s+")).allMatch(fields::contains);
    }
    public static <T> Comparator<T> byName(Function<T,String> name,Function<T,String> id){
        return Comparator.comparing(name,String.CASE_INSENSITIVE_ORDER).thenComparing(id);
    }
    public static <T> Comparator<T> byCategory(Function<T,String> category,Function<T,String> name,Function<T,String> id){
        return Comparator.comparing((T row)->categoryText(category.apply(row)))
            .thenComparing(byName(name,id));
    }
}
