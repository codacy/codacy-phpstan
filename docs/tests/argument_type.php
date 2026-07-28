<?php
//#Patterns: argument.type
//#Issue: {"severity": "Warning", "line": 12, "patternId": "argument.type"}

declare(strict_types=1);

function greet(string $name): void
{
    echo $name;
}

greet(123);
