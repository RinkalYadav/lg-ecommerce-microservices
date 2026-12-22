package com.lg.ecommerce.inventory.controller;

import com.lg.ecommerce.inventory.exception.InventoryException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.*;
import java.util.*;
public final class Queries {
    private Queries(){}
    public static void allow(HttpServletRequest r,String... names){
        var allowed=Set.of(names);
        if(r.getParameterMap().entrySet().stream().anyMatch(e->!allowed.contains(e.getKey())||e.getValue().length!=1||e.getValue()[0].isBlank()))throw InventoryException.bad("Unsupported or repeated query parameter");
    }
    public static Pageable page(int page,int size,String sort,Set<String> fields){
        if(page<0||size<1||size>100)throw InventoryException.bad("Invalid pagination");
        String[] parts=sort.split(",",-1);
        if(parts.length!=2||!fields.contains(parts[0])||!Set.of("asc","desc").contains(parts[1]))throw InventoryException.bad("Invalid sort");
        Sort s=Sort.by(Sort.Direction.fromString(parts[1]),parts[0]);if(!"id".equals(parts[0]))s=s.and(Sort.by(Sort.Direction.fromString(parts[1]),"id"));
        return PageRequest.of(page,size,s);
    }
}
