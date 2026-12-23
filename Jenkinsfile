pipeline {
    agent any

    triggers {
        pollSCM('H/2 * * * *')
    }

    options {
        timestamps()
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '5'))
    }

    environment {
        IMAGE_NAME     = 'shopcalc-20'
        CONTAINER_NAME = 'shopcalc-20'
        REG_NO         = 'SP23-BSE-020'
        HOST_PORT      = '8020'
    }

    stages {
        stage('Build') {
            steps {
                sh 'mvn -B clean compile'
            }
        }

        stage('Test') {
            steps {
                sh 'mvn -B test'
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Package') {
            steps {
                sh 'mvn -B package -DskipTests'
                archiveArtifacts artifacts: 'target/shopcalc.jar', fingerprint: true
            }
        }

        stage('Docker Image') {
            steps {
                sh 'docker build -t "${IMAGE_NAME}:${BUILD_NUMBER}" .'
            }
        }

        stage('Approval') {
            options {
                timeout(time: 10, unit: 'MINUTES')
            }
            steps {
                input message: "Deploy ${IMAGE_NAME}:${BUILD_NUMBER} on port ${HOST_PORT}?", ok: 'Deploy'
            }
        }

        stage('Deploy') {
            steps {
                sh '''
                    docker rm -f "${CONTAINER_NAME}" 2>/dev/null || true
                    docker run -d \
                      --name "${CONTAINER_NAME}" \
                      --restart unless-stopped \
                      -e REG_NO="${REG_NO}" \
                      -p "${HOST_PORT}:8080" \
                      "${IMAGE_NAME}:${BUILD_NUMBER}"
                '''
            }
        }

        stage('Smoke Test') {
            steps {
                sh '''
                    set -e
                    up=0
                    i=1
                    while [ "$i" -le 30 ]; do
                        if curl -sf "http://localhost:${HOST_PORT}/health" >/dev/null 2>&1; then
                            up=1
                            break
                        fi
                        sleep 1
                        i=$((i + 1))
                    done

                    if [ "$up" -ne 1 ]; then
                        echo "Smoke test failed: app did not become healthy on port ${HOST_PORT}"
                        docker logs "${CONTAINER_NAME}" || true
                        exit 1
                    fi

                    s5=$(curl -sf "http://localhost:${HOST_PORT}/score?x=5")
                    echo "/score?x=5 -> ${s5}"
                    if [ "${s5}" != "27" ]; then
                        echo "Smoke test failed: expected 27 for x=5, got '${s5}'"
                        exit 1
                    fi

                    s10=$(curl -sf "http://localhost:${HOST_PORT}/score?x=10")
                    echo "/score?x=10 -> ${s10}"
                    if [ "${s10}" != "47" ]; then
                        echo "Smoke test failed: expected 47 for x=10, got '${s10}'"
                        exit 1
                    fi

                    echo "Smoke test passed!"
                '''
            }
        }
    }

    post {
        success {
            echo "SUCCESS: ${IMAGE_NAME}:${BUILD_NUMBER} built, deployed on port ${HOST_PORT}, and passed smoke tests."
        }
        failure {
            echo "FAILURE: Build #${BUILD_NUMBER} (${IMAGE_NAME}) failed. Check the stage logs above for details."
        }
        always {
            sh '''
                docker image prune -f || true
                active_image=$(docker inspect --format '{{.Image}}' "${CONTAINER_NAME}" 2>/dev/null || true)
                docker images --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' "${IMAGE_NAME}" | while read -r img_id img_ref; do
                    if [ -n "${active_image}" ] && [ "${img_id}" = "${active_image}" ]; then
                        echo "Keeping active image: ${img_ref}"
                    else
                        echo "Removing old image: ${img_ref}"
                        docker rmi "${img_ref}" 2>/dev/null || true
                    fi
                done
            '''
        }
    }
}
