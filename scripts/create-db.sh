#!/bin/bash

DB_NAME="pulse_chat"

if psql -U postgres -lqt | cut -d \| -f 1 | grep -qw "$DB_NAME"; then
    echo "Database '$DB_NAME' already exists."
else
    echo "Creating database '$DB_NAME'..."
    createdb -U postgres "$DB_NAME"
    echo "Database '$DB_NAME' created."
fi