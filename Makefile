# -------------------------------------------------------------------
#
# Copyright (c) 2026 Workday, Inc.
#
# This file is provided to you under the Apache License,
# Version 2.0 (the "License"); you may not use this file
# except in compliance with the License.  You may obtain
# a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
#
# -------------------------------------------------------------------

# Riak CLI Makefile - Uses Gradle for building

.PHONY: all build clean test help jar run run-args info

# Default target
all: build

# Build the project using Gradle
build:
	@echo "Building Riak CLI with Gradle..."
	./gradlew build
	@echo "Build completed successfully!"

# Clean build artifacts
clean:
	@echo "Cleaning build artifacts..."
	./gradlew clean
	@echo "Clean completed!"

# Run tests
test:
	@echo "Running tests..."
	./gradlew test
	@echo "Tests completed!"

# Show help
help: build
	@echo "Showing CLI help..."
	./gradlew run --args="--help"

# Create fat JAR file
jar:
	@echo "Creating fat JAR file..."
	./gradlew shadowJar
	@echo "Fat JAR created: build/libs/riak-cli-fat.jar"
	@echo "This JAR is self-contained and can be run on any machine with Java installed:"
	@echo "  java -jar build/libs/riak-cli-fat.jar --help"

# Run the CLI
run:
	@echo "Running Riak CLI..."
	./gradlew run

# Run the CLI with custom arguments
# Usage: make run-args ARGS="--host localhost --port 10017 --username user --password pass"
run-args:
	@echo "Running Riak CLI with arguments: $(ARGS)"
	./gradlew run --args="$(ARGS)"

# Show project information
info:
	@echo "Riak CLI Project - Using Gradle"
	@echo "==============================="
	@echo "Source: src/main/java/org/openriak/riak/client/cli/"
	@echo "Tests:  src/test/java/org/openriak/riak/client/cli/"
	@echo "Build:  build/libs/"
	@echo "Fat JAR: build/libs/riak-cli-fat.jar (self-contained)"
	@echo "Script: interactive-riak-cli.sh"
	@echo ""
	@echo "Available targets:"
	@echo "  build     - Build the project with Gradle"
	@echo "  clean     - Clean build artifacts"
	@echo "  test      - Run tests"
	@echo "  help      - Show CLI help"
	@echo "  jar       - Create fat JAR file"
	@echo "  run       - Run CLI"
	@echo "  run-args  - Run CLI with custom arguments"
	@echo "  info      - Show this information"
	@echo ""
	@echo "Usage examples:"
	@echo "  make build                    # Build the project"
	@echo "  make jar                      # Create fat JAR"
	@echo "  make run                      # Run interactively"
	@echo "  make run-args ARGS=\"--host localhost --port 10017 --username user --password pass\""
	@echo "  ./interactive-riak-cli.sh --help  # Use shell script"
