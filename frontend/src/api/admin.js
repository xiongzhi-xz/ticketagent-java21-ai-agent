import request from '../utils/request'

export function getCandidates(status) {
  return request.get('/candidates', { params: { status } })
}

export function getCandidateDetail(id) {
  return request.get(`/candidates/${id}`)
}

export function reviewCandidate(id, action) {
  return request.post(`/candidates/${id}/review`, { action })
}

export function ingestCandidate(id) {
  return request.post(`/candidates/${id}/ingest`)
}

export function getDashboard() {
  return request.get('/metrics/dashboard')
}

export function getFailedQuestions(limit = 10) {
  return request.get('/metrics/failed-questions', { params: { limit } })
}
