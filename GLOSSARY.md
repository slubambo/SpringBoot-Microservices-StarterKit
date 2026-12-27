# Starter Kit

The words this project uses for its services, for the people who use them, and for how requests are trusted.

## Language

### Services

**Gateway**:
The single entry point for clients. It decides which **Service** gets a request.
_Avoid_: Proxy, edge server

**Service**:
A program with its own API and its own database. It reaches another service's data only through that service's API.
_Avoid_: App, module, microservice

**Template service**:
The example **Service** that new ones are copied from. It is not meant to be edited into a real one.
_Avoid_: Sample, demo, boilerplate

**Shared module**:
Code that every **Service** includes in its build. It does not run by itself.
_Avoid_: Library, common service

**Optional part**:
A piece of the stack that is off until its name is listed in `COMPOSE_PROFILES`.
_Avoid_: Add-on, plugin, extra

### People and trust

**User**:
A person with an account in the user service.
_Avoid_: Account, member, customer

**Status**:
Whether a **User** may sign in. Only an active user can.
_Avoid_: State, enabled flag

**Role**:
What a **User** may do: `USER` or `ADMIN`.
_Avoid_: User type, permission, authority

**Access token**:
Signed proof of who the **Caller** is and which **Roles** they have, valid for a limited time.
_Avoid_: Session, API key

**Caller**:
The **User** on whose behalf a request is made, also when one **Service** calls another.
_Avoid_: Session user, principal, current account
