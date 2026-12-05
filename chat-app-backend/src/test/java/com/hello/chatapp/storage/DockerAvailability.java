package com.hello.chatapp.storage;

/**
 * Detects whether the local Docker daemon can run disposable storage containers.
 */
final class DockerAvailability {

    private DockerAvailability() {
    }

    /**
     * Returns whether {@code docker info} succeeds.
     *
     * @return {@code true} when the Docker CLI can reach a daemon
     */
    static boolean isAvailable() {
        try {
            Process process = new ProcessBuilder("docker", "info")
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return process.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }
}
