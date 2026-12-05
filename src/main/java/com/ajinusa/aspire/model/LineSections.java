package com.ajinusa.aspire.model;

import java.util.List;

/** A line with some of its sections (e.g. the sections someone may assess on). */
public final class LineSections {

    private final LineRow line;
    private final List<SectionRow> sections;

    public LineSections(LineRow line, List<SectionRow> sections) {
        this.line = line;
        this.sections = sections;
    }

    public LineRow getLine() { return line; }
    public List<SectionRow> getSections() { return sections; }
}
