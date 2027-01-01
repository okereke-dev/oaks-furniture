package com.okereke.oaksfurniture;

import java.util.List;

/** Every problem found in a configuration file, so they can all be fixed at once. */
public class InvalidConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    private final transient List<String> problems;

    public InvalidConfigException(List<String> problems) {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems == null ? List.of(getMessage()) : problems;
    }
}
