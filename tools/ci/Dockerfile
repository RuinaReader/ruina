FROM ubuntu:22.04

ENV DEBIAN_FRONTEND=noninteractive
ENV ANDROID_HOME="/opt/android-sdk"
ENV ANDROID_SDK_ROOT="/opt/android-sdk"
ENV PATH="${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools"

# 1. Install Linux Dependencies
RUN apt-get update && apt-get install -y --no-install-recommends \
    openjdk-25-jdk git cmake curl unzip build-essential \
    pkg-config zlib1g-dev libpng-dev libjpeg-dev libfreetype6-dev \
    libfontconfig1-dev libharfbuzz-dev libfribidi-dev libunibreak-dev \
    libutf8proc-dev libzstd-dev \
    && rm -rf /var/lib/apt/lists/*

# 2. Setup Android SDK
# Using the version from your variable: 14742923
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools && \
    curl -fsSL -o sdk.zip https://dl.google.com/android/repository/commandlinetools-linux-14742923_latest.zip && \
    unzip -q sdk.zip -d ${ANDROID_HOME}/cmdline-tools && \
    mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest && \
    rm sdk.zip

# 3. Install Android Components
# Pre-approving licenses and installing NDK/SDK versions from your script
RUN yes | sdkmanager --sdk_root=${ANDROID_HOME} --licenses && \
    sdkmanager --sdk_root=${ANDROID_HOME} \
    "platform-tools" \
    "platforms;android-36" \
    "build-tools;36.0.0" \
    "ndk;29.0.14206865" \
    "cmake;3.22.1"
