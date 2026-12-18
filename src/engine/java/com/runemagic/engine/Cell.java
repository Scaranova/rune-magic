package com.runemagic.engine;

/** A grid position, 0-based. Shown to players 1-based as "row 2, col 4". */
public record Cell(int row, int col) implements Comparable<Cell> {

    public Cell offset(int dRow, int dCol) {
        return new Cell(row + dRow, col + dCol);
    }

    @Override
    public int compareTo(Cell o) {
        return row != o.row ? Integer.compare(row, o.row) : Integer.compare(col, o.col);
    }

    @Override
    public String toString() {
        return "row " + (row + 1) + ", col " + (col + 1);
    }
}
