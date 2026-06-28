import request from '../utils/request'

export function getTickets(status = 'OPEN') {
  return request.get('/tickets', { params: { status } })
}

export function getTicketDetail(id) {
  return request.get(`/tickets/${id}`)
}

export function claimTicket(id) {
  return request.post(`/tickets/${id}/claim`)
}

export function startProgress(id) {
  return request.post(`/tickets/${id}/progress`)
}

export function resolveTicket(id, resolution) {
  return request.post(`/tickets/${id}/resolve`, { resolution })
}

export function nominateKnowledge(id) {
  return request.post(`/tickets/${id}/nominate`)
}

export function closeTicket(id) {
  return request.post(`/tickets/${id}/close`)
}

export function getTicketEvents(id) {
  return request.get(`/tickets/${id}/events`)
}
