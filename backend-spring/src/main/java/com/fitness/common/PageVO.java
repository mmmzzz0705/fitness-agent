package com.fitness.common;

import java.util.List;

public record PageVO<T>(List<T> list, long total, long page, long size) {
}
