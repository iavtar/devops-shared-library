package org.devops

/**
 * Reusable Docker helpers for use in vars/ pipeline scripts.
 *
 * Usage inside a vars/*.groovy file:
 *   def docker = new org.devops.Docker(this)
 *   docker.buildAndPush('myorg/myapp', env.BUILD_NUMBER, '.', 'dockerhub-creds')
 */
class Docker implements Serializable {

    private static final long serialVersionUID = 1L
    def steps

    Docker(steps) {
        this.steps = steps
    }

    /** Build an image and tag it with both a versioned tag and 'latest'. */
    void build(String image, String tag = 'latest', String context = '.') {
        steps.sh "docker build -t ${image}:${tag} -t ${image}:latest ${context}"
    }

    /** Push both the versioned tag and 'latest' to the registry. */
    void push(String image, String tag = 'latest', String credentialsId, String registry = '') {
        steps.withCredentials([steps.usernamePassword(
            credentialsId: credentialsId,
            usernameVariable: 'DOCKER_USER',
            passwordVariable: 'DOCKER_PASS'
        )]) {
            steps.sh """
                echo \$DOCKER_PASS | docker login ${registry} -u \$DOCKER_USER --password-stdin
                docker push ${image}:${tag}
                docker push ${image}:latest
            """
        }
    }

    /** Convenience: build then push in one call. */
    void buildAndPush(String image, String tag = 'latest', String context = '.', String credentialsId, String registry = '') {
        build(image, tag, context)
        push(image, tag, credentialsId, registry)
    }

    /** Remove local image(s) to free disk space after a push. */
    void cleanup(String image, String tag = 'latest') {
        steps.sh "docker rmi ${image}:${tag} ${image}:latest || true"
    }
}
