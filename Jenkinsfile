pipeline {
    agent any
    tools { jdk 'temurin-25' }
    triggers { pollSCM('H/2 * * * *') }
    options {
        timestamps()
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '20'))
        timeout(time: 30, unit: 'MINUTES')
    }
    environment {
        REGISTRY   = 'localhost:5000'
        IMAGE_NAME = 'eventpro-api'
    }

    stages {
        stage('Test (unit + integration)') {
            steps {
                sh './mvnw -B -ntp clean verify'
            }
        }

        stage('Sonar analysis') {
            steps {
                withSonarQubeEnv('sonarqube') {
                    sh './mvnw -B -ntp sonar:sonar -Dsonar.qualitygate.wait=true -Dsonar.qualitygate.timeout=300'
                }
            }
        }

        stage('Coverage') {
            steps {
                jacoco execPattern: 'target/*.exec',
                       classPattern: 'target/classes',
                       sourcePattern: 'src/main/java'
            }
        }

        stage('Package') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }

        stage('Docker image') {
            steps {
                script {
                    env.IMAGE_REF = "${env.REGISTRY}/${env.IMAGE_NAME}:" +
                        sh(script: 'git rev-parse --short=7 HEAD', returnStdout: true).trim()
                    env.LATEST_REF = "${env.REGISTRY}/${env.IMAGE_NAME}:latest"
                    currentBuild.description = env.IMAGE_REF
                }
                sh 'docker build -t "$IMAGE_REF" .'
            }
        }

        stage('Publish image') {
            steps {
                sh 'docker push "$IMAGE_REF"'
                sh 'docker tag "$IMAGE_REF" "$LATEST_REF"'
                sh 'docker push "$LATEST_REF"'
            }
        }
    }

    post {
        always {
            junit testResults: 'target/surefire-reports/TEST-*.xml,target/failsafe-reports/TEST-*.xml',
                  allowEmptyResults: true
        }
        unsuccessful {
            emailext subject: "[eventpro-api] ${currentBuild.currentResult} #${BUILD_NUMBER}",
                     body: "${JOB_NAME} #${BUILD_NUMBER}: ${BUILD_URL}",
                     to: 'dev@eventpro.local'
        }
        cleanup {
            cleanWs()
        }
    }
}