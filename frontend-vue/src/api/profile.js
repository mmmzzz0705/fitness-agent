import http from './http'

export const getProfile = () => http.get('/profile')
export const updateProfile = (data) => http.put('/profile', data)
