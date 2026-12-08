variable "region" {
  type    = string
  default = "ap-south-1"
}

variable "environment" {
  type    = string
  default = "dev"
}

variable "domain_name" {
  description = "Route 53 hosted zone domain, e.g. example.com"
  type        = string
}

variable "api_subdomain" {
  type    = string
  default = "api"
}
