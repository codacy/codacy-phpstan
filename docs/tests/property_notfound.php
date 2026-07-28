<?php
//#Patterns: property.notFound
//#Issue: {"severity": "Warning", "line": 13, "patternId": "property.notFound"}

declare(strict_types=1);

class Point
{
    public int $x = 0;
}

$point = new Point();
echo $point->y;
