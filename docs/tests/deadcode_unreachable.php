<?php
//#Patterns: deadCode.unreachable
//#Issue: {"severity": "Warning", "line": 10, "patternId": "deadCode.unreachable"}

declare(strict_types=1);

function doFoo(): int
{
    return 1;
    echo 'unreachable';
}
