<?php declare(strict_types=1);

function doFoo(): int
{
    return 1;
    echo 'unreachable';
}
